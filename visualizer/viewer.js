"use strict";

const $ = (id) => document.getElementById(id);
const num = new Intl.NumberFormat("en-US");
const decimal = new Intl.NumberFormat("en-US", { maximumFractionDigits: 0 });
const colors = {
  ink: "#edf4ff", muted: "#a8bad4", route: "#7aa9ff", best: "#ff7489",
  optimal: "#78e6c0", average: "#b2a3e8", fresh: "#ffad76",
};
const populationPageSize = 24;
const optimumToleranceKm = 1e-6;
const baselineDetail = "Focus a city triplet to find its stop on the map.";
const radians = Math.PI / 180;
const originLat = 37.5 * radians;
const meridian = -96;
const cone = (Math.sin(29.5 * radians) + Math.sin(45.5 * radians)) / 2;
const albersC = Math.cos(29.5 * radians) ** 2 + 2 * cone * Math.sin(29.5 * radians);
const albersR = (lat) => Math.sqrt(albersC - 2 * cone * Math.sin(lat)) / cone;
const originR = albersR(originLat);

function project(lon, lat) {
  const angle = (lon - meridian) * radians * cone;
  const radius = albersR(lat * radians);
  return [radius * Math.sin(angle), radius * Math.cos(angle) - originR];
}

const states = stateBoundaries.map((state) => state.map((ring) => ring.map(([lon, lat]) => project(lon, lat))));
const mapBounds = states.flat(2).reduce(([minX, minY, maxX, maxY], [x, y]) => [
  Math.min(minX, x), Math.min(minY, y), Math.max(maxX, x), Math.max(maxY, y),
], [Infinity, Infinity, -Infinity, -Infinity]);

function newRun() {
  return { cities: new Map(), cityOrder: [], frames: [], version: 0 };
}

function readRow(run, raw) {
  const line = raw.replace(/\r$/, "");
  if (!line) return;
  if (!run.version) {
    if (!/^gats-replay\t[23]$/.test(line)) throw new Error("Choose a version 2 or 3 GATS replay.");
    run.version = Number(line.at(-1));
    return;
  }
  const [kind, ...cells] = line.split("\t");
  if (kind === "C" && cells.length === 5 && !run.frames.length) {
    const [id, name, state, rawLat, rawLon] = cells;
    const lat = Number(rawLat);
    const lon = Number(rawLon);
    if (!/^[A-Z]{3}$/.test(id) || !name || run.cities.has(id) || !rawLat || !rawLon ||
        !Number.isFinite(lat) || !Number.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180) {
      throw new Error("The replay has an invalid city row.");
    }
    const city = { id, name, state, lon, lat, point: project(lon, lat) };
    run.cities.set(id, city);
    run.cityOrder.push(city);
    return;
  }
  if (kind === "O" && run.version === 3 && !run.frames.length && !run.optimum) {
    const [rawKm, rawAdjustment, route] = cells;
    const [km, adjustment] = [Number(rawKm), Number(rawAdjustment)];
    if (!(km > 0) || !Number.isFinite(km) || !rawAdjustment || !Number.isFinite(adjustment) ||
        route?.length !== run.cityOrder.length || new Set(route).size !== run.cityOrder.length ||
        !/^[A-Z]+$/.test(route)) {
      throw new Error("The replay has an invalid optimal tour.");
    }
    const ids = [...route].map((letter) => run.cityOrder[letter.charCodeAt(0) - 65]?.id);
    if (ids.some((id) => !id)) throw new Error("The optimal tour includes an unknown city.");
    run.optimum = { km, adjustment, chromosome: decodeChromosome(run, ids.join("-"), 0) };
    return;
  }
  if (kind === "P" && run.version === 3) {
    const frame = run.frames.at(-1);
    const [generation, ...routes] = cells;
    if (!frame || frame.gen !== Number(generation) || frame.population?.generation === frame.gen ||
        !routes.length || run.cityOrder.length > 26 || routes.some((route) => !isPhenotype(route, run.cityOrder.length))) {
      throw new Error("The replay has an invalid population snapshot.");
    }
    run.population = frame.population = { generation: frame.gen, routes };
    return;
  }
  if (kind !== "G" || cells.length !== (run.version === 3 ? 12 : 10) || !run.cities.size) {
    throw new Error("The replay has an invalid row.");
  }
  const metrics = cells.slice(0, 6).concat(cells.slice(7, 9));
  const [gen, best, mean, meanCoverage, maxCoverage, km, leaderScore, leaderKm] = metrics.map(Number);
  if (metrics.some((value) => !value || !Number.isFinite(Number(value))) || gen !== run.frames.length + 1) {
    throw new Error("The replay has an invalid generation row.");
  }

  const previous = run.frames.at(-1);
  const leader = decodeChromosome(run, cells[9], gen);
  const chromosome = cells[6] ? (cells[6] === cells[9] ? leader : decodeChromosome(run, cells[6], gen)) : previous?.chromosome;
  if (!chromosome) throw new Error("The first generation needs a winning chromosome.");
  let recent = previous?.recent || new Map();
  if (previous?.chromosome !== chromosome) {
    recent = new Map([...recent].filter(([id, discovered]) => chromosome.stops.has(id) && gen - discovered < 12));
    for (const id of chromosome.stops.keys()) {
      if (!previous?.chromosome.stops.has(id)) recent.set(id, gen);
    }
  }
  const newStops = [...recent].filter(([, discovered]) => gen - discovered < 12).map(([id]) => id);
  const shortestKm = cells[10] ? Number(cells[10]) : undefined;
  const shortestGeneration = cells[11] ? Number(cells[11]) : 0;
  if ((shortestKm === undefined) !== (shortestGeneration === 0) ||
      (shortestKm !== undefined && !(shortestKm > 0 && Number.isFinite(shortestKm))) ||
      !Number.isInteger(shortestGeneration) || shortestGeneration < 0 || shortestGeneration > gen) {
    throw new Error("The replay has an invalid complete-tour record.");
  }
  if (run.optimum && !run.optimalGeneration && Math.abs(shortestKm - run.optimum.km) <= optimumToleranceKm) {
    run.optimalGeneration = shortestGeneration;
  }
  run.maxFitness = Math.max(run.maxFitness ?? 1, best, mean);
  if (shortestKm !== undefined) run.firstCompleteGeneration ??= gen;
  run.frames.push({
    gen, best, mean, meanCoverage, maxCoverage, km, chromosome, newStops, recent, leader, leaderScore, leaderKm,
    shortestKm, shortestGeneration, population: run.population,
  });
}

function isPhenotype(route, cityCount) {
  let seen = 0;
  for (let i = 0; i < route.length; i++) {
    const city = route.charCodeAt(i) - 65;
    if (city < 0 || city >= cityCount) return false;
    const bit = 1 << city;
    if (seen & bit) return false;
    seen |= bit;
  }
  return true;
}

function decodeChromosome(run, source, gen) {
  const genes = source.split("-");
  if (genes.some((gene) => !/^[A-Z]{3}$/.test(gene))) throw new Error("The replay has an invalid triplet.");
  const stops = new Map();
  for (const gene of genes) {
    if (run.cities.has(gene) && !stops.has(gene)) stops.set(gene, stops.size + 1);
  }
  return { genes, stops, gen };
}

function parseReplay(contents) {
  const run = newRun();
  for (const line of contents.split("\n")) readRow(run, line);
  if (!run.frames.length) throw new Error("The replay contains no generations.");
  run.total = run.frames.length;
  return run;
}

function canvasContext(id) {
  const canvas = $(id);
  const { width, height } = canvas.getBoundingClientRect();
  const ratio = window.devicePixelRatio || 1;
  const scaledWidth = Math.max(1, Math.round(width * ratio));
  const scaledHeight = Math.max(1, Math.round(height * ratio));
  if (canvas.width !== scaledWidth || canvas.height !== scaledHeight) {
    canvas.width = scaledWidth;
    canvas.height = scaledHeight;
  }
  const ctx = canvas.getContext("2d");
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
  ctx.clearRect(0, 0, width, height);
  return { ctx, width, height };
}

function trace(ctx, points) {
  points.forEach(([x, y], i) => i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y));
}

function cartesian(city) {
  const lon = city.lon * radians;
  const lat = city.lat * radians;
  return [Math.cos(lat) * Math.cos(lon), Math.cos(lat) * Math.sin(lon), Math.sin(lat)];
}

function greatCircle(from, to, pixel) {
  const a = cartesian(from);
  const b = cartesian(to);
  const angle = Math.acos(Math.max(-1, Math.min(1, a.reduce((sum, n, i) => sum + n * b[i], 0))));
  if (angle < 1e-6 || angle > Math.PI - 1e-6) return [pixel(from.point), pixel(to.point)];
  const points = [];
  for (let i = 0; i <= 18; i++) {
    const wa = Math.sin(angle * (1 - i / 18));
    const wb = Math.sin(angle * i / 18);
    const [x, y, z] = a.map((n, j) => n * wa + b[j] * wb);
    points.push(pixel(project(Math.atan2(y, x) / radians, Math.atan2(z, Math.hypot(x, y)) / radians)));
  }
  return points;
}

let run;
let index = 0;
let activeCity;
let lastMapDraw;
let mapHitPoints = [];
let populationPage = 0;
let displayedPopulation;
let displayedPopulationPage;
let streamController;
let following = false;
let playing = false;
let previousTime = 0;
let playbackAnimation;
let playbackCursor = 0;
let displayedChromosome;
let scheduledRender;

function drawMap(frame) {
  const canvas = $("map");
  const tours = [
    ["Optimal tour", run.optimum?.chromosome, colors.optimal, $("show-optimal").checked],
    ["Best so far", frame.chromosome, colors.best, $("show-best").checked],
    ["Generation leader", frame.leader, colors.route, $("show-leader").checked],
  ].filter(([, chromosome, , visible]) => chromosome && visible);
  $("map-optimal-legend").hidden = !run.optimum;
  const recent = new Set($("show-best").checked ? frame.newStops : []);
  const state = [run, ...tours.map(([, chromosome, color]) => chromosome.gen + color),
    activeCity, [...recent].join(","), canvas.clientWidth, canvas.clientHeight, window.devicePixelRatio];
  if (lastMapDraw?.length === state.length && lastMapDraw.every((previous, i) => previous === state[i])) return;
  lastMapDraw = state;
  const { ctx, width, height } = canvasContext("map");
  if (!width || !height) return;
  const [left, top, right, bottom] = mapBounds;
  const inset = width > 700 ? 37 : 20;
  const scale = Math.min((width - 2 * inset) / (right - left), (height - 2 * inset) / (bottom - top));
  const pixel = ([x, y]) => [width / 2 + (x - (left + right) / 2) * scale,
    height / 2 + (y - (top + bottom) / 2) * scale];

  ctx.strokeStyle = "#203654";
  ctx.lineWidth = 0.8;
  ctx.beginPath();
  for (let lat = 25; lat <= 55; lat += 5) {
    trace(ctx, Array.from({ length: 41 }, (_, i) => pixel(project(-135 + i * 2, lat))));
  }
  for (let lon = -130; lon <= -60; lon += 10) {
    trace(ctx, Array.from({ length: 17 }, (_, i) => pixel(project(lon, 20 + i * 2.5))));
  }
  ctx.stroke();

  ctx.fillStyle = "#182b45";
  ctx.strokeStyle = "#38516e";
  ctx.lineWidth = 0.9;
  for (const state of states) {
    ctx.beginPath();
    for (const ring of state) {
      trace(ctx, ring.map(pixel));
      ctx.closePath();
    }
    ctx.fill("evenodd");
    ctx.stroke();
  }

  const edges = new Map();
  const stops = new Map();
  const routeLabels = [];
  for (const [name, chromosome, color] of tours) {
    const ids = [...chromosome.stops.keys()];
    routeLabels.push(name + ". " + (ids.map((id) => run.cities.get(id).name).join(", ") || "No cities discovered"));
    ids.forEach((id, i) => {
      stops.set(id, color);
      if (ids.length < 2) return;
      const next = ids[(i + 1) % ids.length];
      const key = id < next ? id + next : next + id;
      if (!edges.has(key)) edges.set(key, { from: id, to: next, colors: new Set() });
      edges.get(key).colors.add(color);
    });
  }
  ctx.lineCap = "round";
  for (const { from, to, colors: sharedColors } of edges.values()) {
    const highlighted = from === activeCity || to === activeCity;
    ctx.beginPath();
    trace(ctx, greatCircle(run.cities.get(from), run.cities.get(to), pixel));
    const width = 2 + (sharedColors.size - 1) * 2;
    ctx.lineWidth = width + (highlighted ? 5 : 2);
    ctx.strokeStyle = "rgba(10, 18, 33, 0.86)";
    ctx.stroke();
    if (highlighted) {
      ctx.lineWidth = width + 3;
      ctx.strokeStyle = colors.fresh;
      ctx.stroke();
    }
    let stroke = width;
    for (const color of sharedColors) {
      ctx.lineWidth = stroke;
      ctx.strokeStyle = color;
      ctx.stroke();
      stroke -= 2;
    }
  }

  mapHitPoints = [];
  const cities = [...run.cities.values()];
  cities.sort((a, b) => Number(stops.has(a.id)) - Number(stops.has(b.id)));
  for (const city of cities) {
    const [x, y] = pixel(city.point);
    const visited = stops.has(city.id);
    const emphasis = activeCity === city.id || recent.has(city.id);
    const size = emphasis ? 6.3 : visited ? 4.7 : 3.55;
    mapHitPoints.push({ city, x, y });
    if (emphasis) {
      ctx.beginPath();
      ctx.arc(x, y, 11, 0, 2 * Math.PI);
      ctx.fillStyle = "rgba(255, 173, 118, .25)";
      ctx.fill();
    }
    ctx.beginPath();
    ctx.arc(x, y, size, 0, Math.PI * 2);
    ctx.fillStyle = emphasis ? colors.fresh : stops.get(city.id) ?? "#182b45";
    ctx.strokeStyle = emphasis || visited ? "#0b172a" : "#8ba4c7";
    ctx.lineWidth = 1.35;
    ctx.fill();
    ctx.stroke();
  }

  const labeled = [...mapHitPoints].sort((a, b) => Number(b.city.id === activeCity) - Number(a.city.id === activeCity)
    || Number(stops.has(b.city.id)) - Number(stops.has(a.city.id)));
  const boxes = [];
  ctx.font = '600 11px "Avenir Next", Avenir, sans-serif';
  ctx.textBaseline = "middle";
  ctx.lineWidth = 3.2;
  ctx.lineJoin = "round";
  for (const { city, x, y } of labeled) {
    if (city.id !== activeCity && !recent.has(city.id) && (width < 425 || !stops.has(city.id))) continue;
    const labelWidth = ctx.measureText(city.name).width;
    const options = [[x + 8, y - 9], [x - labelWidth - 8, y - 9], [x + 8, y + 10], [x - labelWidth - 8, y + 10]];
    const placed = options.find(([lx, ly]) => lx >= 3 && lx + labelWidth < width - 3 &&
      ly > 8 && ly < height - 8 &&
      !boxes.some((box) => lx < box.right && lx + labelWidth > box.left && Math.abs(ly - box.y) < 13) &&
      !mapHitPoints.some((p) => p.city !== city && p.x > lx - 3 && p.x < lx + labelWidth + 3 && Math.abs(p.y - ly) < 7));
    if (!placed) continue;
    const [lx, ly] = placed;
    boxes.push({ left: lx - 3, right: lx + labelWidth + 3, y: ly });
    ctx.strokeStyle = "rgba(14, 26, 47, .96)";
    ctx.strokeText(city.name, lx, ly);
    ctx.fillStyle = city.id === activeCity ? colors.fresh : colors.ink;
    ctx.fillText(city.name, lx, ly);
  }
  canvas.setAttribute("aria-label", "Tour comparison. " + routeLabels.join(". "));
}

function drawChart(id, coverage) {
  const { ctx, width, height } = canvasContext(id);
  const left = 33;
  const right = width - 7;
  const top = 14;
  const bottom = height - 11;
  const frames = run.frames;
  const count = run.total || frames.length;
  const max = coverage ? run.cities.size : run.maxFitness;
  const x = (i) => left + (right - left) * i / Math.max(1, count - 1);
  const y = (value) => bottom - (bottom - top) * Math.min(1, Math.max(0, value / max));
  const keyA = coverage ? "maxCoverage" : "best";
  const keyB = coverage ? "meanCoverage" : "mean";
  const optimum = coverage ? undefined : run.optimum;

  ctx.font = "10px monospace";
  ctx.textBaseline = "middle";
  for (const factor of [0, 0.5, 1]) {
    const value = max * factor;
    const label = value >= 1000 ? Math.round(value / 1000) + "k" : Math.round(value);
    const row = y(value);
    ctx.strokeStyle = "#35445c";
    ctx.beginPath();
    trace(ctx, [[left, row], [right, row]]);
    ctx.stroke();
    ctx.fillStyle = colors.muted;
    ctx.fillText(label, 0, row);
  }
  if (optimum) {
    const optimumY = y(optimum.km - optimum.adjustment);
    ctx.strokeStyle = "#9cebd7";
    ctx.setLineDash([4, 3]);
    ctx.beginPath();
    trace(ctx, [[left, optimumY], [right, optimumY]]);
    ctx.stroke();
    ctx.setLineDash([]);
  }

  const sampleEvery = Math.max(1, Math.floor(count / Math.max(1, right - left)));
  const series = [
    [(frame) => frame[keyB], colors.average, 0],
    [(frame) => frame[keyA], coverage ? colors.route : colors.best, 0],
  ];
  if (optimum) {
    // A complete route's weighted distance uses the chart's fitness scale.
    if (run.firstCompleteGeneration) {
      series.push([(frame) => frame.shortestKm - optimum.adjustment, colors.optimal, run.firstCompleteGeneration - 1]);
    }
  }
  for (const [value, color, start] of series) {
    ctx.strokeStyle = color;
    ctx.lineWidth = 1.5;
    ctx.beginPath();
    ctx.moveTo(x(start), y(value(frames[start])));
    for (let i = start + sampleEvery; i < frames.length; i += sampleEvery) ctx.lineTo(x(i), y(value(frames[i])));
    ctx.lineTo(x(frames.length - 1), y(value(frames.at(-1))));
    ctx.stroke();
  }

  ctx.strokeStyle = colors.fresh;
  ctx.lineWidth = 1;
  ctx.beginPath();
  trace(ctx, [[x(index), top], [x(index), bottom]]);
  ctx.stroke();
  ctx.fillStyle = colors.fresh;
  ctx.beginPath();
  ctx.arc(x(index), y(frames[index][keyA]), 3.1, 0, Math.PI * 2);
  ctx.fill();

  if (optimum && run.optimalGeneration) {
    const hitX = x(run.optimalGeneration - 1);
    const hitY = y(optimum.km - optimum.adjustment);
    ctx.strokeStyle = colors.optimal;
    ctx.fillStyle = colors.optimal;
    ctx.beginPath();
    trace(ctx, [[hitX, top], [hitX, hitY]]);
    ctx.stroke();
    ctx.beginPath();
    ctx.arc(hitX, hitY, 3.7, 0, Math.PI * 2);
    ctx.fill();
    ctx.textAlign = hitX > (left + right) / 2 ? "right" : "left";
    ctx.fillText("Optimal · " + num.format(run.optimalGeneration), hitX + (ctx.textAlign === "right" ? -4 : 4), top);
    ctx.textAlign = "left";
  }
}

function setActiveCity(id) {
  if (activeCity === id || !run?.frames.length) return;
  activeCity = id;
  const frame = visibleFrame();
  drawMap(run.frames[index]);
  updateGeneDetail(frame);
}

function updateGeneDetail(frame) {
  const city = run.cities.get(activeCity);
  const order = frame.chromosome.stops.get(activeCity);
  $("gene-detail").textContent = city
    ? `${city.id} · ${city.name}, ${city.state} · ${order ? "stop " + order + " of " + frame.chromosome.stops.size : "undiscovered"}`
    : baselineDetail;
  for (const button of $("genes").querySelectorAll("button")) {
    button.classList.toggle("active", button.dataset.city === activeCity);
  }
}

function renderGenome(frame) {
  const fresh = new Set(frame.newStops);
  if (displayedChromosome !== frame.chromosome) {
    const focusedCity = document.activeElement?.dataset.city;
    const fragment = document.createDocumentFragment();
    const seen = new Set();
    for (const id of frame.chromosome.genes) {
      const city = run.cities.get(id);
      const cell = document.createElement(city ? "button" : "span");
      cell.className = "gene";
      cell.textContent = id;
      if (city) {
        const duplicate = seen.has(id);
        seen.add(id);
        cell.type = "button";
        cell.dataset.city = id;
        cell.classList.add(duplicate ? "repeat" : "coding");
        cell.setAttribute("aria-label", `${id}, ${city.name}, ${duplicate ? "duplicate" : "stop " + frame.chromosome.stops.get(id)}`);
      }
      fragment.append(cell);
    }
    $("genes").replaceChildren(fragment);
    displayedChromosome = frame.chromosome;
    if (focusedCity) $("genes").querySelector(`[data-city="${focusedCity}"]`)?.focus({ preventScroll: true });
  }
  for (const button of $("genes").querySelectorAll(".coding")) {
    button.classList.toggle("found", fresh.has(button.dataset.city));
  }
  updateGeneDetail(frame);
}

function visibleFrame() {
  const frame = run.frames[index];
  return $("route-mode").value === "leader"
    ? { ...frame, chromosome: frame.leader, km: frame.leaderKm, best: frame.leaderScore, newStops: [] }
    : frame;
}

function render() {
  if (!run?.frames.length) return;
  const frame = visibleFrame();
  const leaderMode = $("route-mode").value === "leader";
  const total = run.total || run.frames.length;
  $("generation").textContent = num.format(frame.gen);
  $("total").textContent = "/ " + num.format(total);
  $("record").textContent = leaderMode ? "Showing this generation’s fittest individual"
    : "Best fitness recorded in generation " + num.format(frame.chromosome.gen);
  $("fitness-label").textContent = leaderMode ? "Leader fitness" : "Best fitness";
  $("genome-title").textContent = leaderMode ? "Generation leader chromosome" : "Winning chromosome";
  $("timeline").max = run.frames.length;
  $("timeline").value = frame.gen;
  $("timeline").setAttribute("aria-valuetext", "Generation " + frame.gen + " of " + total);
  $("coverage").textContent = frame.chromosome.stops.size + " / " + run.cities.size;
  $("distance").textContent = frame.chromosome.stops.size > 1 ? decimal.format(frame.km) + " km" : "—";
  $("fitness").textContent = decimal.format(frame.best);
  const newStops = $("show-best").checked ? run.frames[index].newStops : [];
  $("discovered").textContent = newStops.length
    ? "New " + (newStops.length === 1 ? "stop" : "stops") + " · " + newStops.map((id) => run.cities.get(id).name).join(", ")
    : "";
  renderBenchmark(frame);
  renderGenome(frame);
  renderPopulation(frame.population);
  drawMap(run.frames[index]);
  drawChart("fitness-chart", false);
  drawChart("coverage-chart", true);
}

function renderBenchmark(frame) {
  const optimum = run.optimum;
  $("benchmark").hidden = $("optimal-legend").hidden = $("shortest-legend").hidden = !optimum;
  if (!optimum) return;

  const label = decimal.format(optimum.km) + " km";
  const reached = run.optimalGeneration && frame.gen >= run.optimalGeneration;
  const accuracy = reached ? 100 : Math.min(99.99, (optimum.km / frame.shortestKm) * 100);
  $("optimum-distance").textContent = label;
  $("optimal-legend-value").textContent = "Optimal tour · " + label;
  $("accuracy").textContent = frame.shortestKm ? accuracy.toFixed(2) + "%" : "—";
  $("accuracy-detail").textContent = frame.shortestKm
    ? "Shortest complete tour · " + decimal.format(frame.shortestKm) + " km"
    : "Waiting for a complete tour.";
  $("benchmark").classList.toggle("reached", Boolean(reached));
  $("optimal-generation").hidden = !reached;
  if (reached) $("optimal-generation").textContent = "Optimal tour reached in gen " + num.format(run.optimalGeneration);
}

function renderPopulation(snapshot) {
  if (snapshot === displayedPopulation && populationPage === displayedPopulationPage) return;
  const cards = $("population-cards");
  displayedPopulation = snapshot;
  displayedPopulationPage = populationPage;

  $("population-pages").hidden = !snapshot;
  if (!snapshot) {
    $("population-detail").textContent = run.version === 2
      ? "This replay was recorded without population snapshots."
      : "Waiting for the first population snapshot.";
    cards.replaceChildren();
    return;
  }
  const pageCount = Math.ceil(snapshot.routes.length / populationPageSize);
  populationPage = Math.max(0, Math.min(populationPage, pageCount - 1));
  displayedPopulationPage = populationPage;
  const start = populationPage * populationPageSize;
  const end = Math.min(start + populationPageSize, snapshot.routes.length);
  $("population-detail").textContent = "Generation " + num.format(snapshot.generation)
    + " · Showing " + num.format(start + 1) + "–" + num.format(end) + " of " + num.format(snapshot.routes.length);
  $("population-page").textContent = (populationPage + 1) + " / " + pageCount;
  $("population-prev").disabled = populationPage === 0;
  $("population-next").disabled = populationPage + 1 === pageCount;

  const fragment = document.createDocumentFragment();
  for (let i = start; i < end; i++) {
    const route = snapshot.routes[i];
    const card = document.createElement("article");
    card.className = "population-card";
    const heading = document.createElement("header");
    const name = document.createElement("strong");
    const count = document.createElement("small");
    name.textContent = "Individual " + num.format(i + 1);
    count.textContent = route.length + " / " + run.cityOrder.length;
    heading.append(name, count);
    card.append(heading);

    if (route) {
      const stops = document.createElement("ol");
      for (const letter of route) {
        const stop = document.createElement("li");
        stop.textContent = run.cityOrder[letter.charCodeAt(0) - 65].name;
        stops.append(stop);
      }
      card.append(stops);
    } else {
      const empty = document.createElement("p");
      empty.textContent = "No city genes expressed.";
      card.append(empty);
    }
    fragment.append(card);
  }
  cards.replaceChildren(fragment);
}

function scheduleRender() {
  if (scheduledRender) return;
  scheduledRender = requestAnimationFrame(() => {
    scheduledRender = undefined;
    render();
  });
}

function seek(next) {
  if (!run?.frames.length) return;
  index = Math.max(0, Math.min(run.frames.length - 1, next));
  scheduleRender();
}

function showRun(nextRun, name, frame = 0) {
  run = nextRun;
  index = frame;
  activeCity = undefined;
  displayedChromosome = undefined;
  displayedPopulationPage = undefined;
  populationPage = 0;
  $("source").textContent = name;
  render();
}

function setError(message = "") {
  $("error").textContent = message;
  $("error").hidden = !message;
}

function setFollowing(value) {
  following = value;
  $("follow").hidden = !streamController || following;
  $("play").hidden = Boolean(streamController);
  $("speed").hidden = Boolean(streamController);
}

function stopPlayback() {
  playing = false;
  cancelAnimationFrame(playbackAnimation);
  $("play").textContent = "Play";
}

function showExperimentSettings() {
  const experiment = $("experiment").value;
  for (const fieldset of $("run-settings-form").querySelectorAll("[data-experiments]")) {
    const applicable = fieldset.dataset.experiments.split(" ").includes(experiment);
    fieldset.hidden = !applicable;
    fieldset.disabled = !applicable;
  }
}

$("experiment").addEventListener("change", showExperimentSettings);
$("run-settings-form").addEventListener("submit", (event) => {
  event.preventDefault();
  if (!streamController) startStream();
});
showExperimentSettings();

function stopStream() {
  streamController?.abort();
  streamController = undefined;
  setFollowing(false);
  $("live").textContent = "Run Java live";
  $("experiment").disabled = false;
  $("run-variables").disabled = false;
  $("live").classList.remove("running");
}

async function startStream() {
  if (location.protocol === "file:") {
    setError("Start the local server with python3 visualizer/serve.py to run Java live.");
    return;
  }
  const form = $("run-settings-form");
  if (!form.checkValidity()) {
    $("run-settings").open = true;
    form.reportValidity();
    return;
  }
  const option = $("experiment").selectedOptions[0];
  const query = new URLSearchParams();
  query.set("experiment", option.value);
  for (const [name, value] of new FormData(form)) {
    const input = form.elements.namedItem(name);
    query.set(name, input.type === "number" ? String(input.valueAsNumber) : value.trim());
  }

  stopPlayback();
  setError();
  const controller = new AbortController();
  streamController = controller;
  $("experiment").disabled = true;
  $("run-variables").disabled = true;
  setFollowing(true);
  $("live").textContent = "Stop live run";
  $("live").classList.add("running");
  const incoming = newRun();
  try {
    const response = await fetch("/live?" + query, { signal: controller.signal, headers: { "X-Gats-Live": "1" } });
    if (response.status === 400 && response.headers.get("Content-Type")?.startsWith("text/plain")) {
      $("run-settings").open = true;
      throw new Error(await response.text());
    }
    if (!response.ok) throw new Error(response.status === 409 ? "A live run is already winding down. Try again in a moment." : "Could not start the Java solver.");
    incoming.total = Number(response.headers.get("X-Gats-Generations"));
    const name = "Java live · " + option.textContent + " · seed " + response.headers.get("X-Gats-Seed");
    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    let pending = "";
    for (;;) {
      const { done, value } = await reader.read();
      if (streamController !== controller) return;
      if (done) break;
      const lines = (pending + value).split("\n");
      pending = lines.pop();
      for (const line of lines) readRow(incoming, line);
      if (!incoming.frames.length) continue;
      if (run !== incoming) showRun(incoming, name);
      if (following) seek(incoming.frames.length - 1);
      else scheduleRender();
    }
    if (pending) readRow(incoming, pending);
    const last = incoming.frames.at(-1);
    const reachedOptimum = last?.gen === incoming.optimalGeneration;
    if (!last || last.population?.generation !== last.gen || last.gen > incoming.total ||
        (last.gen !== incoming.total && !reachedOptimum)) {
      throw new Error(last ? "The live connection ended at generation " + num.format(last.gen) + " before the run finished."
        : "The live connection ended before the first generation.");
    }
    incoming.total = last.gen;
    if (following) seek(last.gen - 1);
    else scheduleRender();
    const status = reachedOptimum ? "Optimum reached" : "Java run complete";
    $("source").textContent = name.replace("Java live", status);
  } catch (error) {
    if (!controller.signal.aborted) {
      if (run === incoming) $("source").textContent = $("source").textContent.replace("Java live", "Java run interrupted");
      setError(error.message);
    }
  } finally {
    if (streamController === controller) stopStream();
  }
}

function play(time) {
  if (!playing) return;
  if (previousTime) {
    playbackCursor += Math.min(150, time - previousTime) * Number($("speed").value) / 1000;
    seek(Math.floor(playbackCursor));
  }
  previousTime = time;
  if (index >= run.frames.length - 1) stopPlayback();
  else playbackAnimation = requestAnimationFrame(play);
}

$("file").addEventListener("change", async () => {
  const file = $("file").files[0];
  if (!file) return;
  try {
    const nextRun = parseReplay(await file.text());
    stopPlayback();
    stopStream();
    setError();
    showRun(nextRun, file.name);
  } catch (error) {
    setError(error.message);
  } finally {
    $("file").value = "";
  }
});

$("live").addEventListener("click", () => {
  if (streamController) {
    stopStream();
    $("source").textContent = $("source").textContent.replace("Java live", "Java run stopped");
  } else startStream();
});
$("timeline").addEventListener("input", (event) => {
  stopPlayback();
  setFollowing(false);
  seek(Number(event.target.value) - 1);
});
$("restart").addEventListener("click", () => {
  stopPlayback();
  setFollowing(false);
  seek(0);
});
$("follow").addEventListener("click", () => {
  setFollowing(true);
  seek(run.frames.length - 1);
});
$("play").addEventListener("click", () => {
  if (playing) {
    stopPlayback();
    return;
  }
  if (index >= run.frames.length - 1) seek(0);
  playing = true;
  previousTime = 0;
  playbackCursor = index;
  $("play").textContent = "Pause";
  playbackAnimation = requestAnimationFrame(play);
});
$("route-mode").addEventListener("change", scheduleRender);
function scrubTo(next) {
  stopPlayback();
  setFollowing(false);
  seek(next);
}

for (const id of ["fitness-chart", "coverage-chart"]) {
  $(id).addEventListener("click", (event) => {
    if (!run) return;
    const rect = $(id).getBoundingClientRect();
    const fraction = (event.clientX - rect.left - 33) / (rect.width - 40);
    scrubTo(Math.round(fraction * (run.total - 1)));
  });
  new ResizeObserver(scheduleRender).observe($(id));
}
$("optimal-generation").addEventListener("click", () => scrubTo(run.optimalGeneration - 1));
$("population-prev").addEventListener("click", () => {
  populationPage--;
  scheduleRender();
});
$("population-next").addEventListener("click", () => {
  populationPage++;
  scheduleRender();
});

for (const id of ["show-best", "show-leader", "show-optimal"]) {
  $(id).addEventListener("change", scheduleRender);
}
$("map").addEventListener("pointermove", (event) => {
  const rect = $("map").getBoundingClientRect();
  const x = event.clientX - rect.left;
  const y = event.clientY - rect.top;
  let closest;
  let distance = 16;
  for (const point of mapHitPoints) {
    const candidate = Math.hypot(point.x - x, point.y - y);
    if (candidate < distance) {
      closest = point.city.id;
      distance = candidate;
    }
  }
  setActiveCity(closest);
});
$("map").addEventListener("pointerleave", () => setActiveCity(undefined));
new ResizeObserver(scheduleRender).observe($("map"));
$("genes").addEventListener("pointerover", (event) => setActiveCity(event.target.dataset.city));
$("genes").addEventListener("pointerleave", () => setActiveCity(undefined));
$("genes").addEventListener("focusin", (event) => setActiveCity(event.target.dataset.city));
$("genes").addEventListener("focusout", (event) => setActiveCity(event.relatedTarget?.dataset.city));
async function loadDemo() {
  try {
    const bytes = Uint8Array.from(atob(demoReplayGzip), (value) => value.charCodeAt(0));
    const stream = new Blob([bytes]).stream().pipeThrough(new DecompressionStream("gzip"));
    const contents = await new Response(stream).text();
    if (!run && !streamController) showRun(parseReplay(contents), "Java demo · seed 42", 54);
  } catch (error) {
    if (!run) setError(error.message);
  }
}

loadDemo();
