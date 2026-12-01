package com;

import static com.ZipLocation.getLatLongDistance;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.StringJoiner;
import java.util.random.RandomGenerator;

public class GeneticAlgorithmTravellingSalesman {
	// Exact Held–Karp solution for this fixed city catalog and distance function.
	static final double OPTIMAL_TOUR_KM = 13523.309065536;
	static final String OPTIMAL_TOUR = "AMRECBTDKPQLFOGHISJN";
	static final int CLOSED_TOUR_SCORE_ADJUSTMENT = 5000;
	private static final int COVERAGE_PENALTY = 1000;
	// Larger than any 20-leg tour in the fixed catalog. Distance is ranked to the
	// nearest millimeter, with a micrometer per duplicate as the tiebreaker.
	private static final int COVERAGE_SCORE_STEP = 100_000;
	private static final double DISTANCE_RESOLUTION = 1_000_000;
	private static final int POPULATION_SNAPSHOT_INTERVAL = 10;
	private static final List<ZipLocation> CITIES = List.of(
			new ZipLocation("37501", "Memphis", "TN", 35.15, -90.05, "AAA"),
			new ZipLocation("90210", "Beverly Hills", "CA", 34.088808, -118.40612, "BBB"),
			new ZipLocation("89101", "Las Vegas", "NV", 36.17208, -115.12237, "CCC"),
			new ZipLocation("98102", "Seattle", "WA", 47.63287, -122.32253, "DDD"),
			new ZipLocation("80201", "Denver", "CO", 39.75, -104.99, "EEE"),
			new ZipLocation("60652", "Chicago", "IL", 41.7446, -87.71188, "FFF"),
			new ZipLocation("04101", "Portland", "ME", 43.6606, -70.2589, "GGG"),
			new ZipLocation("11256", "Brooklyn", "NY", 40.645099, -73.945032, "HHH"),
			new ZipLocation("23294", "Richmond", "VA", 37.633316, -77.54775, "III"),
			new ZipLocation("32801", "Orlando", "FL", 28.53988, -81.37267, "JJJ"),
			new ZipLocation("83701", "Boise", "ID", 43.622, -116.322, "KKK"),
			new ZipLocation("55199", "Minneapolis", "MN", 44.943, -93.093, "LLL"),
			new ZipLocation("78201", "San Antonio", "TX", 29.4685, -98.5264, "MMM"),
			new ZipLocation("70112", "New Orleans", "LA", 29.956, -90.079, "NNN"),
			new ZipLocation("15122", "Pittsburgh", "PA", 40.366, -79.897, "OOO"),
			new ZipLocation("59101", "Billings", "MT", 45.774, -108.500, "PPP"),
			new ZipLocation("58501", "Bismark", "ND", 46.823, -100.774, "QQQ"),
			new ZipLocation("87500", "Santa Fe", "NM", 35.791, -105.993, "RRR"),
			new ZipLocation("29401", "Charleston", "SC", 32.7795, -79.937, "SSS"),
			new ZipLocation("94101", "San Francisco", "CA", 37.78, -122.42, "TTT")
	);

	private final Config config;
	private final Experiment experiment;
	private final short[] invertedCityGenes = new short[CITIES.size()];
	private final short[] expressedCityGenes = new short[CITIES.size()];
	private final RandomGenerator random;
	private final ReplayWriter replay;
	private final boolean consoleOutput;
	private final int populationSize;
	private final int generationLimit;
	private final int chromosomeLength;
	private final int duplicatePenalty;
	private final double shuffleMultiplier;
	private final int inversionPercentage;
	private final int tournamentSize;
	private final double[] mutationPercentages;
	private final byte[] cityIndex = new byte[Gene.TRIPLET_COUNT];
	private final double[][] distances = new double[CITIES.size()][CITIES.size()];
	private final int[] routeBuffer = new int[CITIES.size()];
	private final short[] shuffleBuffer;
	private final int[] shuffleCuts = new int[5];
	private final int[] shuffleSections = new int[4];
	private final NumberFormat numberFormat = NumberFormat.getInstance();

	private Chromosome bestIndividual;
	private int bestIndividualGeneration;
	private double shortestCompleteTour = Double.POSITIVE_INFINITY;
	private int shortestCompleteTourGeneration;
	private int firstCompleteGeneration;
	private int firstOptimalGeneration;
	private double bestAverageScore = Double.POSITIVE_INFINITY;
	private long mutations;

	public GeneticAlgorithmTravellingSalesman(Config config) {
		this(config, new Random(), null);
	}

	public GeneticAlgorithmTravellingSalesman(Config config, RandomGenerator random, ReplayWriter replay) {
		this(config, random, replay, true);
	}

	public GeneticAlgorithmTravellingSalesman(Config config, RandomGenerator random, ReplayWriter replay, boolean consoleOutput) {
		this(config, random, replay, consoleOutput, Experiment.BASELINE);
	}

	public GeneticAlgorithmTravellingSalesman(Config config, RandomGenerator random, ReplayWriter replay,
			boolean consoleOutput, Experiment experiment) {
		this.config = config;
		this.experiment = experiment;
		this.random = random;
		this.replay = replay;
		this.consoleOutput = consoleOutput;
		populationSize = config.getNUMBER_OF_CHROMOSOMES_PER_GENERATION();
		generationLimit = config.getNUMBER_OF_GENERATIONS_TO_RUN();
		chromosomeLength = CITIES.size() * config.getCHROMOSOME_LENGTH_MULTIPLIER();
		duplicatePenalty = config.getDUPLICATE_LOCATION_SCORE_PENALTY();
		shuffleMultiplier = config.getCHROMOSOME_SHUFFLE_ODDS_MULTIPLIER();
		inversionPercentage = config.getInversionPercentage();
		tournamentSize = config.getTournamentSize();
		mutationPercentages = new double[] {
			config.getFIRST_MUTATION_PERCENTAGE(),
			config.getSECOND_MUTATION_PERCENTAGE(),
			config.getTHIRD_MUTATION_PERCENTAGE()
		};
		shuffleBuffer = new short[chromosomeLength];

		Arrays.fill(cityIndex, (byte) -1);
		for (int i = 0; i < CITIES.size(); i++) {
			ZipLocation from = CITIES.get(i);
			cityIndex[Gene.encode(from.id())] = (byte) i;
			for (int j = 0; j < CITIES.size(); j++) {
				ZipLocation to = CITIES.get(j);
				distances[i][j] = getLatLongDistance(from.latitude(), from.longitude(), to.latitude(), to.longitude());
			}
		}

		numberFormat.setMaximumFractionDigits(4);
		numberFormat.setGroupingUsed(false);
	}

	public void commenceAlgorithm() {
		run();
	}

	public RunResult run() {
		return run(true);
	}

	public RunResult run(boolean stopAtOptimum) {
		bestIndividual = null;
		bestIndividualGeneration = 0;
		shortestCompleteTour = Double.POSITIVE_INFINITY;
		shortestCompleteTourGeneration = 0;
		firstCompleteGeneration = 0;
		firstOptimalGeneration = 0;
		bestAverageScore = Double.POSITIVE_INFINITY;
		mutations = 0;

		if (replay != null) {
			replay.writeCities(CITIES);
			replay.writeBenchmark(OPTIMAL_TOUR_KM, experiment == Experiment.BASELINE ? CLOSED_TOUR_SCORE_ADJUSTMENT : 0, OPTIMAL_TOUR);
		}
		List<Chromosome> population = initialPopulation();
		double shuffleOdds = 0;
		long totalTime = 0;
		for (int generation = 1; generation <= generationLimit; generation++) {
			long start = System.nanoTime();
			if (generation > 1) {
				population = breedGeneration(population, shuffleOdds);
			}
			GenerationStats stats = scoreGeneration(population, generation);
			if (generation > 1) {
				shuffleOdds = stats.meanCoverage() * shuffleMultiplier;
			}
			long elapsed = System.nanoTime() - start;
			totalTime += elapsed;
			boolean reachedOptimum = stopAtOptimum && firstOptimalGeneration != 0;
			boolean finished = reachedOptimum || generation == generationLimit;

			if (replay != null) {
				replay.writeGeneration(generation, stats.meanFitness(), stats.meanCoverage(), stats.maxCoverage(),
						bestIndividualGeneration, bestIndividual, stats.leader(),
						shortestCompleteTour, shortestCompleteTourGeneration);
				if (generation == 1 || finished || generation % POPULATION_SNAPSHOT_INTERVAL == 0) {
					replay.writePopulation(generation, population, this::appendPhenotype);
				}
				if (!finished) {
					replay.awaitNextGeneration();
				}
			}
			if (consoleOutput && generation > 1) {
				printGeneration(generation, stats, elapsed, totalTime);
			}
			if (reachedOptimum) {
				if (consoleOutput) {
					System.out.println("Known optimum reached at generation " + generation + ".");
				}
				break;
			}
		}

		if (consoleOutput) {
			printSolution();
		}
		return new RunResult(firstCompleteGeneration, shortestCompleteTour, firstOptimalGeneration);
	}

	public record RunResult(int firstCompleteGeneration, double shortestCompleteTourKm, int firstOptimalGeneration) {}

	private List<Chromosome> initialPopulation() {
		List<Chromosome> population = new ArrayList<>(populationSize);
		for (int i = 0; i < populationSize; i++) {
			Chromosome chromosome = new Chromosome(chromosomeLength);
			for (int j = 0; j < chromosomeLength; j++) {
				chromosome.addGene(randomGene());
			}
			population.add(chromosome);
			if (consoleOutput) {
				System.out.println(i + ":" + chromosome);
			}
		}
		return population;
	}

	private List<Chromosome> breedGeneration(List<Chromosome> population, double shuffleOdds) {
		boolean tournament = experiment == Experiment.TOURNAMENT;
		if (!tournament) {
			population.sort(null);
		}
		List<Chromosome> candidates = tournament ? population : population.subList(0, populationSize / 2);
		ParentSampler sampler = tournament ? null : new ParentSampler(candidates, config);
		boolean useInversion = experiment == Experiment.INVERSION || tournament;

		List<Chromosome> children = new ArrayList<>(populationSize);
		for (int i = 0; i < populationSize; i++) {
			int first = tournament ? pickTournament(candidates, random, -1, tournamentSize) : sampler.pick(random);
			int second = tournament ? pickTournament(candidates, random, first, tournamentSize) : sampler.pickOther(random, first);
			Chromosome prefix = candidates.get(first);
			Chromosome suffix = candidates.get(second);
			// Both parent orders are equally likely.
			if (random.nextBoolean()) {
				Chromosome swap = prefix;
				prefix = suffix;
				suffix = swap;
			}
			Chromosome child = new Chromosome(prefix, suffix, random.nextInt(chromosomeLength + 1));
			boolean mutated = false;
			for (double probability : mutationPercentages) {
				if (random.nextInt(100) < probability) {
					child.setGeneAtPosition(randomGene(), random.nextInt(chromosomeLength));
					mutations++;
					mutated = true;
				}
			}
			if (!mutated && random.nextInt(100) < shuffleOdds) {
				child.shuffle(random, shuffleBuffer, shuffleCuts, shuffleSections);
			}
			if (useInversion && shouldTryInversion()) {
				improveByInversion(child);
			}
			children.add(child);
		}
		return children;
	}

	private GenerationStats scoreGeneration(List<Chromosome> population, int generation) {
		double totalFitness = 0;
		int totalCoverage = 0;
		int maxCoverage = 0;
		Chromosome leader = null;
		for (Chromosome chromosome : population) {
			scoreChromosomeFitness(chromosome);
			double fitness = chromosome.getFitnessScore();
			totalFitness += fitness;
			int coverage = chromosome.getLocationsFound();
			totalCoverage += coverage;
			maxCoverage = Math.max(maxCoverage, coverage);
			if (leader == null || fitness < leader.getFitnessScore()) {
				leader = chromosome;
			}
			if (coverage == CITIES.size() && chromosome.getRouteDistanceKm() < shortestCompleteTour - 1e-6) {
				if (firstCompleteGeneration == 0) {
					firstCompleteGeneration = generation;
				}
				shortestCompleteTour = chromosome.getRouteDistanceKm();
				shortestCompleteTourGeneration = generation;
				if (firstOptimalGeneration == 0 && Math.abs(shortestCompleteTour - OPTIMAL_TOUR_KM) <= 1e-6) {
					firstOptimalGeneration = generation;
				}
			}
		}
		if (bestIndividual == null || leader.getFitnessScore() < bestIndividual.getFitnessScore()) {
			bestIndividual = leader;
			bestIndividualGeneration = generation;
		}

		return new GenerationStats(totalFitness / populationSize, (double) totalCoverage / populationSize, maxCoverage, leader);
	}

	void scoreChromosomeFitness(Chromosome chromosome) {
		DecodedRoute route = decodeRoute(chromosome);
		int routeLength = route.length();
		double weightedDistance = (CITIES.size() - 1) * CLOSED_TOUR_SCORE_ADJUSTMENT;
		double routeDistanceKm = 0;
		if (routeLength > 1) {
			int previous = routeBuffer[routeLength - 1];
			for (int i = 0; i < routeLength; i++) {
				int current = routeBuffer[i];
				double distance = distances[current][previous];
				weightedDistance -= CLOSED_TOUR_SCORE_ADJUSTMENT;
				weightedDistance += distance;
				routeDistanceKm += distance;
				previous = current;
			}
		}

		int missing = CITIES.size() - routeLength;
		double fitness = experiment == Experiment.BASELINE
				? (missing * COVERAGE_PENALTY + route.duplicates() * duplicatePenalty) + weightedDistance
				: missing * COVERAGE_SCORE_STEP + Math.round(routeDistanceKm * DISTANCE_RESOLUTION) / DISTANCE_RESOLUTION
						+ route.duplicates() * 1e-9;
		chromosome.setFitness(fitness, routeLength, weightedDistance, routeDistanceKm);
	}

	private DecodedRoute decodeRoute(Chromosome chromosome) {
		return decodeRoute(chromosome, null);
	}

	private DecodedRoute decodeRoute(Chromosome chromosome, short[] expressedGenes) {
		int seen = 0;
		int size = 0;
		int duplicates = 0;
		for (int i = 0; i < chromosome.getLength(); i++) {
			int city = cityIndex[chromosome.getGeneAtPosition(i)];
			if (city < 0) {
				continue;
			}
			int bit = 1 << city;
			if ((seen & bit) == 0) {
				seen |= bit;
				if (expressedGenes != null) {
					expressedGenes[size] = chromosome.getGeneAtPosition(i);
				}
				routeBuffer[size++] = city;
			} else {
				duplicates++;
			}
		}
		return new DecodedRoute(size, duplicates);
	}

	private boolean shouldTryInversion() {
		// Preserve the previous random draw for seeded runs at the default 10%.
		if (inversionPercentage == 10) {
			return random.nextInt(10) == 0;
		}
		return inversionPercentage > 0 && random.nextInt(100) < inversionPercentage;
	}

	static int pickTournament(List<Chromosome> population, RandomGenerator random, int excluded, int size) {
		int bound = population.size() - (excluded < 0 ? 0 : 1);
		int winner = -1;
		for (int draw = 0; draw < size; draw++) {
			int candidate = random.nextInt(bound);
			if (excluded >= 0 && candidate >= excluded) {
				candidate++;
			}
			if (winner < 0 || population.get(candidate).compareTo(population.get(winner)) < 0) {
				winner = candidate;
			}
		}
		return winner;
	}

	boolean improveByInversion(Chromosome chromosome) {
		int length = decodeRoute(chromosome, expressedCityGenes).length();
		int start = 0;
		int end = 0;
		double bestGain = 1e-6;
		for (int i = 0; i < length - 2; i++) {
			int a = routeBuffer[i];
			int b = routeBuffer[i + 1];
			for (int j = i + 2; j < length; j++) {
				if (i == 0 && j == length - 1) {
					continue; // The two edges would share the first city.
				}
				int c = routeBuffer[j];
				int d = routeBuffer[(j + 1) % length];
				double gain = distances[a][b] + distances[c][d] - distances[a][c] - distances[b][d];
				if (gain > bestGain) {
					bestGain = gain;
					start = i + 1;
					end = j;
				}
			}
		}
		if (start == end) {
			return false;
		}

		// Rename all occurrences so duplicates cannot jump ahead of a city's new first occurrence.
		Arrays.fill(invertedCityGenes, (short) -1);
		for (int i = start; i <= end; i++) {
			invertedCityGenes[routeBuffer[i]] = expressedCityGenes[end - (i - start)];
		}
		for (int i = 0; i < chromosome.getLength(); i++) {
			int city = cityIndex[chromosome.getGeneAtPosition(i)];
			if (city >= 0 && invertedCityGenes[city] >= 0) {
				chromosome.setGeneAtPosition(invertedCityGenes[city], i);
			}
		}
		return true;
	}

	private short randomGene() {
		return (short) random.nextInt(Gene.TRIPLET_COUNT);
	}

	private void appendPhenotype(Chromosome chromosome, StringBuilder row) {
		int stops = decodeRoute(chromosome).length();
		for (int i = 0; i < stops; i++) {
			row.append((char) ('A' + routeBuffer[i]));
		}
	}

	String phenotypeToString(Chromosome chromosome) {
		int stops = decodeRoute(chromosome).length();
		StringJoiner triplets = new StringJoiner("-");
		for (int i = 0; i < stops; i++) {
			triplets.add(CITIES.get(routeBuffer[i]).id());
		}
		return triplets.toString();
	}

	private void printSolution() {
		System.out.println(phenotypeToString(bestIndividual));
		StringJoiner names = new StringJoiner(" - \n");
		for (int i = 0; i < bestIndividual.getLocationsFound(); i++) {
			ZipLocation city = CITIES.get(routeBuffer[i]);
			names.add(city.city() + " " + city.state());
		}
		System.out.println("best solution found: " + format(bestIndividual.getLocationsFound())
				+ " locations / " + format(bestIndividual.getTotalDistance()) + " Total Distance / "
				+ format(bestIndividual.getFitnessScore()) + " fitness score. / Gen Found: " + bestIndividualGeneration);
		System.out.println(names);
	}

	private void printGeneration(int generation, GenerationStats stats, long elapsed, long totalTime) {
		double meanMs = (double) totalTime / generation / 1_000_000;
		long remainingSeconds = (long) ((generationLimit - generation) * meanMs / 1000);
		bestAverageScore = Math.min(bestAverageScore, stats.meanFitness());
		System.out.println("---------------------------------------------------------------");
		System.out.println("Gen: " + generation + "/" + generationLimit + " - "
				+ format(generation * 100.0 / generationLimit) + "% - Est. Time Remaining: " + timeFormat(remainingSeconds));
		if (generation == bestIndividualGeneration) {
			System.out.println("Best Ever Individual Found! Score: " + bestIndividual.getFitnessScore());
			System.out.println("Best Individual: " + bestIndividual);
		}
		double mutationRate = mutations * 100.0 / ((long) (generation - 1) * populationSize * mutationPercentages.length);
		System.out.println("Mutation Rate: " + format(mutationRate) + "%");
		System.out.println("Current Performance: " + format(100 - (stats.meanFitness() / bestAverageScore - 1)) + "%");
		System.out.println("Gen's Avg Score: " + format(stats.meanFitness()) + " / Best Avg Score: " + format(bestAverageScore)
				+ " / Best Score: " + format(bestIndividual.getFitnessScore()));
		System.out.println("Gen's Avg Locations found: " + stats.meanCoverage() + " / Gen's Most Locations Found: " + stats.maxCoverage());
		System.out.println("Gen's time: " + format(elapsed / 1_000_000.0) + "ms. / Avg Gen Time: "
				+ format(meanMs) + "ms. / Total Time: " + timeFormat(totalTime / 1_000_000_000));
	}

	private String format(double value) {
		return numberFormat.format(value);
	}

	private static String timeFormat(long seconds) {
		return String.format("%d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60);
	}

	private record DecodedRoute(int length, int duplicates) {}
	private record GenerationStats(double meanFitness, double meanCoverage, int maxCoverage, Chromosome leader) {}
}
