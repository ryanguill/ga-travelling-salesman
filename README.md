This is a version of a genetic algorithm I have written in a few different languages. The purpose is to solve the travelling salesman problem by breeding and evolving a set of solutions.

To make it harder and more accurate to an evolution simulation, the actual cities are represented as certain genes, but the genes in the individual are random, meaning that the "city" genes that are actual phenotypic must be discovered, as well as then evolved to be in order. 

At a high level, fitness is measured as having discovered the actual locations and minimizing distance, while penalizing visiting the same city more than once.

Mutation, chromosome shuffling and bonuses to reward fitness are options that can be adjusted to achieve very different performance characteristics.

On the first run, a default set of parameters will be written to the home directory, which can then be adjusted for future runs.

## Build and run

Use JDK 17 or later. The Java solver has no runtime dependencies beyond the JDK.

```sh
javac --release 17 -sourcepath src -d out/production/ga-travelling-salesman src/Main.java
java -cp out/production/ga-travelling-salesman Main
```

The console defaults to 5,000 individuals over up to 500 generations. Existing
properties files can override either setting. Parent selection samples the
top half of the population using cumulative fitness weights and draws two
distinct individuals. Changes to the sampler and random draws mean a seed
from the old solver will follow a different trajectory.

## Tests

```sh
javac --release 17 -cp 'src:libs/*' -d out/test test/com/*.java
java -cp 'out/test:libs/*' org.junit.runner.JUnitCore com.ChromosomeTest com.FitnessScoringTest com.GeneticAlgorithmTravellingSalesmanTest com.ParentSamplerTest com.ExperimentTest
```

## Watch the solver live

From the repo root, run this with Python 3 and JDK 17 or later on your PATH.

```sh
python3 visualizer/serve.py
```

Open [Route Genome](http://127.0.0.1:8765/) and click **Run Java live**. By default, the server
starts a fresh Java process with 1,000 individuals and a 500-generation limit. It
pauses for 25 ms between generations so you can watch cities emerge and tours
change. The map overlays the best-so-far tour in red, the current generation
leader in blue, and the exact optimal tour in green. Select a legend item
to show or hide that route. The Fitness and City coverage graphs are always
visible.

The exact closed tour is 13,523.309 km. It was computed with Held–Karp dynamic
programming over the same city coordinates and great-circle distances. Accuracy is the optimum divided by
the shortest complete tour found so far. Once the solver matches the optimum,
the solver saves that generation’s population and stops. The viewer highlights
that generation in the Fitness graph.
The benchmark and shortest complete tour are plotted as equivalent
closed-tour scores on the fitness axis.

Population cards show unique cities in first-occurrence order for each
individual. Snapshots are recorded at generation one, every tenth generation,
and the final generation. Scrub back and click **Follow live** to catch up.
The solver continues while you inspect earlier generations.

Open `visualizer/index.html` directly for a 500-generation baseline replay of seed 42. To
replay a different recording, compile Java as above, export a run, and use
**Open replay** in the viewer.

```sh
java -Dgats.seed=42 -cp out/production/ga-travelling-salesman Main --replay out/run.gats
```

This uses your normal `~/gats/gats.properties` settings. The seed is optional.
The viewer shows the great-circle length of the closed tour in kilometers. The
legacy console’s “Total Distance” is a fitness component that includes a
coverage adjustment. For a complete 20-city tour it is 5,000 less than the
geographic length because the baseline starts with 19 legs and scoring
subtracts 20.

### Solver experiments

Choose an experiment next to **Run Java live**. The CLI accepts the same modes
through `-Dgats.experiment=<mode>` and defaults to `baseline`.

Open **Run settings** before starting a live run to change its population, generation
limit, chromosome length, seed, mutation chances, or shuffle multiplier. The
panel also shows the inversion, selection, and fitness controls that apply to
the selected experiment. Leave the seed blank for a random run.

| Mode | Rules |
| --- | --- |
| `baseline` | Original weighted fitness and roulette selection from the top half |
| `fitness` | Most distinct cities, then shortest tour to the nearest millimeter, then fewest duplicates |
| `inversion` | Coverage-first fitness plus one improving 2-opt move on about 10% of offspring when a move exists |
| `tournament` | Fitness and inversion plus three-draw tournaments from the entire population |

Inversion renames the cities in the reversed segment throughout the
chromosome. It preserves the cities found and the positions of neutral genes.
The exact optimum measures progress and marks the graph when reached.

To compare the modes, run the headless benchmark. It rotates experiment
order across seeds and runs the full budget after reaching the optimum. It
excludes rendering, replay output, and live delays.

```sh
javac --release 17 -sourcepath src -d out/experiments tools/CompareExperiments.java
java -Xms512m -Xmx512m -cp out/experiments CompareExperiments > out/experiments/results.csv
```

By default this compares seeds 42–49 at 1,000 individuals and 5,000 generations.
A zero generation in the CSV means that run never reached the milestone.

### Replay format

A recording is UTF-8, tab-separated text. It begins with `gats-replay<TAB>3`.

- `C` rows contain a triplet, city name, state, latitude, and longitude.
- The `O` row contains the exact optimum in kilometers, the closed-tour fitness
  adjustment, and the optimum’s city sequence.
- `G` rows contain the 1-based generation, best fitness so far, population
  mean fitness, population mean coverage, generation maximum coverage, best
  tour kilometers, best chromosome on improvement (empty otherwise),
  generation leader fitness, generation leader tour kilometers, generation
  leader chromosome, shortest complete tour kilometers (empty until found),
  and the generation that first found that distance (zero until found).
- `P` rows follow the corresponding generation row. They contain its
  generation number and one city sequence per individual, including empty
  sequences. City sequences use `A` for the first city row, `B` for the second,
  and so on. Chromosomes use hyphen-separated triplets.

The viewer also opens version 2 replays. Those files contain the historical
map and fitness data. Version 3 adds the optimal tour and population snapshots.

The map uses simplified 2017 Census state boundaries from
[U.S. Atlas](https://github.com/topojson/us-atlas).
