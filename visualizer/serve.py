"""Compile the Java solver and serve the local browser visualizer."""

from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import re
from secrets import randbits
from subprocess import PIPE, Popen, run
from tempfile import TemporaryDirectory
from threading import Lock
from urllib.parse import parse_qs, urlsplit

ROOT = Path(__file__).resolve().parent.parent
CLASSES = ROOT / "out" / "visualizer-java"
POPULATION = 1000
GENERATIONS = 500
LIVE_RUN = Lock()
EXPERIMENTS = {"baseline", "fitness", "inversion", "tournament"}


# Live settings use the same property names as the Java CLI.
INTEGER_LIMITS = {
    "NUMBER_OF_CHROMOSOMES_PER_GENERATION": (50, 10_000),
    "NUMBER_OF_GENERATIONS_TO_RUN": (50, 5_000),
    "CHROMOSOME_LENGTH_MULTIPLIER": (2, 20),
    "FIRST_MUTATION_PERCENTAGE": (0, 100),
    "SECOND_MUTATION_PERCENTAGE": (0, 100),
    "THIRD_MUTATION_PERCENTAGE": (0, 100),
    "INVERSION_PERCENTAGE": (0, 100),
    "TOURNAMENT_SIZE": (2, 10),
    "DUPLICATE_LOCATION_SCORE_PENALTY": (0, 100_000),
    "SUPER_INDIVIDUAL_BONUS_FIRST": (0, 100_000),
    "SUPER_INDIVIDUAL_BONUS_SECOND": (0, 100_000),
    "SUPER_INDIVIDUAL_BONUS_THIRD": (0, 100_000),
}
SHUFFLE = "CHROMOSOME_SHUFFLE_ODDS_MULTIPLIER"


def live_settings(query):
    settings = {
        "NUMBER_OF_CHROMOSOMES_PER_GENERATION": POPULATION,
        "NUMBER_OF_GENERATIONS_TO_RUN": GENERATIONS,
    }
    seed = None
    for key, values in query.items():
        if key == "experiment":
            continue
        if len(values) != 1:
            raise ValueError("Each setting needs exactly one value.")
        value = values[0]

        if key == "seed":
            if not value:
                continue
            if not re.fullmatch(r"-?[0-9]{1,19}", value) or not -(1 << 63) <= int(value) < (1 << 63):
                raise ValueError("Enter a seed between −9223372036854775808 and 9223372036854775807.")
            seed = int(value)
        elif key == SHUFFLE:
            if not re.fullmatch(r"[0-9]{1,2}(?:\.[0-9])?", value) or float(value) > 99.9:
                raise ValueError("Enter a shuffle multiplier from 0 to 99.9 in steps of 0.1.")
            settings[key] = value
        elif key in INTEGER_LIMITS:
            minimum, maximum = INTEGER_LIMITS[key]
            if not re.fullmatch(r"[0-9]{1,6}", value) or not minimum <= int(value) <= maximum:
                label = key.replace("_", " ").capitalize()
                raise ValueError(f"{label} must be a whole number from {minimum} to {maximum}.")
            settings[key] = int(value)
        else:
            raise ValueError("Unknown run setting.")
    return settings, randbits(63) if seed is None else seed


class Handler(SimpleHTTPRequestHandler):
    def do_GET(self):
        location = urlsplit(self.path)
        if location.path != "/live":
            super().do_GET()
            return

        if self.headers.get("X-Gats-Live") != "1":
            self.send_error(400, "Open the visualizer to start a live run")
            return
        query = parse_qs(location.query, keep_blank_values=True)
        experiments = query.get("experiment", ["baseline"])
        if len(experiments) != 1 or experiments[0] not in EXPERIMENTS:
            self.send_error(400, "Unknown solver experiment")
            return
        try:
            settings, seed = live_settings(query)
        except ValueError as error:
            self.send_response(400)
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.end_headers()
            self.wfile.write(str(error).encode())
            return
        if not LIVE_RUN.acquire(blocking=False):
            self.send_error(409, "A live run is already active")
            return
        try:
            self.stream_run(experiments[0], settings, seed)
        except (BrokenPipeError, ConnectionResetError):
            pass
        finally:
            LIVE_RUN.release()

    def stream_run(self, experiment, run_settings, seed):
        with TemporaryDirectory(prefix="gats-live-") as home:
            settings = Path(home) / "gats"
            settings.mkdir()
            (settings / "gats.properties").write_text(
                "".join(f"{key}={value}\n" for key, value in run_settings.items()),
                encoding="utf-8",
            )
            command = [
                "java", f"-Duser.home={home}", f"-Dgats.seed={seed}", f"-Dgats.experiment={experiment}",
                "-cp", str(CLASSES), "Main", "--live",
            ]
            with Popen(command, stdout=PIPE) as process:
                try:
                    self.send_response(200)
                    self.send_header("Content-Type", "text/plain; charset=utf-8")
                    self.send_header("Cache-Control", "no-store")
                    self.send_header("X-Gats-Seed", str(seed))
                    self.send_header("X-Gats-Generations", str(run_settings["NUMBER_OF_GENERATIONS_TO_RUN"]))
                    self.end_headers()
                    for line in process.stdout:
                        self.wfile.write(line)
                        self.wfile.flush()
                finally:
                    if process.poll() is None:
                        process.terminate()


if __name__ == "__main__":
    CLASSES.mkdir(parents=True, exist_ok=True)
    run(["javac", "--release", "17", "-sourcepath", str(ROOT / "src"), "-d", str(CLASSES),
         str(ROOT / "src" / "Main.java")], check=True)
    handler = partial(Handler, directory=ROOT / "visualizer")
    with ThreadingHTTPServer(("127.0.0.1", 8765), handler) as server:
        print("Route Genome is running at http://127.0.0.1:8765", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
