package com;

import static com.ChromosomeTest.chromosome;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Properties;
import java.util.List;
import java.util.Random;
import org.junit.Test;

public class ExperimentTest {
	@Test
	public void fitnessRanksCoverageThenDistanceThenDuplicates() {
		var solver = solver(Experiment.FITNESS);
		var missing = chromosome("AAA-BBB-CCC");
		var clean = chromosome("AAA-BBB-CCC-FFF");
		var duplicate = chromosome("AAA-AAA-BBB-CCC-FFF");
		var longer = chromosome("AAA-CCC-BBB-FFF");
		for (var candidate : List.of(missing, clean, duplicate, longer)) {
			solver.scoreChromosomeFitness(candidate);
		}
		assertTrue(duplicate.compareTo(missing) < 0);
		assertTrue(clean.compareTo(duplicate) < 0);
		assertTrue(clean.getRouteDistanceKm() < longer.getRouteDistanceKm());
		assertTrue(duplicate.compareTo(longer) < 0);
	}

	@Test
	public void inversionShortensTourWithoutChangingCoverageOrNeutralPositions() {
		var solver = solver(Experiment.INVERSION);
		var candidate = chromosome("AAA-MMM-RRR-EEE-TTT-BBB-CCC-DDD-ZZZ-KKK-PPP-QQQ-LLL-FFF-OOO-GGG-HHH-III-SSS-JJJ-NNN-EEE-TTT");
		solver.scoreChromosomeFitness(candidate);
		double previousDistance = candidate.getRouteDistanceKm();
		int coverage = candidate.getLocationsFound();
		short neutral = candidate.getGeneAtPosition(8);

		assertTrue(solver.improveByInversion(candidate));
		solver.scoreChromosomeFitness(candidate);

		assertTrue(candidate.getRouteDistanceKm() < previousDistance);
		assertEquals(20, coverage);
		assertEquals(coverage, candidate.getLocationsFound());
		assertEquals(neutral, candidate.getGeneAtPosition(8));
		assertEquals(2, Arrays.stream(candidate.toString().split("-"))
				.filter(gene -> !gene.equals("ZZZ")).count() - candidate.getLocationsFound());
	}

	@Test
	public void inversionLeavesAnOptimalTourAlone() {
		String genome = String.join("-", GeneticAlgorithmTravellingSalesman.OPTIMAL_TOUR.chars()
				.mapToObj(c -> String.valueOf((char) c).repeat(3)).toList());
		var candidate = chromosome(genome);
		assertFalse(solver(Experiment.INVERSION).improveByInversion(candidate));
		assertEquals(genome, candidate.toString());
	}

	@Test
	public void tournamentFindsTheFittestSampleAndExcludesTheFirstParent() {
		var worst = chromosome("AAA");
		var best = chromosome("BBB");
		var middle = chromosome("CCC");
		worst.setFitness(30, 1, 0, 0);
		best.setFitness(10, 1, 0, 0);
		middle.setFitness(20, 1, 0, 0);
		var population = List.of(worst, best, middle);
		Random draws = new Random(42) {
			private int draw;

			@Override
			public int nextInt(int bound) {
				return draw++ % bound;
			}
		};
		assertEquals(1, GeneticAlgorithmTravellingSalesman.pickTournament(population, draws, -1, 3));
		assertEquals(2, GeneticAlgorithmTravellingSalesman.pickTournament(population, draws, 1, 3));
	}

	@Test
	public void runSettingsReachTheSolverAndRoundTripThroughProperties() {
		Properties settings = new Properties();
		settings.setProperty("FIRST_MUTATION_PERCENTAGE", "100");
		settings.setProperty("INVERSION_PERCENTAGE", "0");
		settings.setProperty("TOURNAMENT_SIZE", "5");

		Config config = new Config(new Config(settings).createPropertiesFile());
		assertEquals(100, config.getFIRST_MUTATION_PERCENTAGE(), 0);
		assertEquals(0, config.getInversionPercentage());
		assertEquals(5, config.getTournamentSize());
		assertEquals(10, new Config(null).getInversionPercentage());
		assertEquals(3, new Config(null).getTournamentSize());
	}

	@Test
	public void reachingTheOptimumEndsTheRunAndSavesTheFinalPopulation() {
		Properties settings = new Properties();
		settings.setProperty("NUMBER_OF_CHROMOSOMES_PER_GENERATION", "1000");
		Config config = new Config(settings);
		assertEquals(500, config.getNUMBER_OF_GENERATIONS_TO_RUN());
		StringWriter recording = new StringWriter();

		var result = new GeneticAlgorithmTravellingSalesman(config, new Random(43),
				new ReplayWriter(new PrintWriter(recording)), false, Experiment.TOURNAMENT).run();

		int generation = result.firstOptimalGeneration();
		assertTrue(generation > 0 && generation < 500);
		assertEquals(GeneticAlgorithmTravellingSalesman.OPTIMAL_TOUR_KM, result.shortestCompleteTourKm(), 1e-6);
		List<String> rows = recording.toString().lines().toList();
		assertEquals(generation, rows.stream().filter(row -> row.startsWith("G\t")).count());
		assertTrue(rows.get(rows.size() - 1).startsWith("P\t" + generation + "\t"));
		assertEquals(1002, rows.get(rows.size() - 1).split("\t", -1).length);
	}

	private static GeneticAlgorithmTravellingSalesman solver(Experiment experiment) {
		return new GeneticAlgorithmTravellingSalesman(new Config(null), new Random(42), null, false, experiment);
	}
}
