package com;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Properties;
import java.util.Random;
import org.junit.Test;

public class GeneticAlgorithmTravellingSalesmanTest {
	@Test
	public void seededReplayHasEveryGenerationAndBestFitnessImprovesMonotonically() {
		String replay = run(42);
		assertEquals(replay, run(42));
		String[] rows = replay.split("\\R");
		assertEquals("gats-replay\t3", rows[0]);
		assertEquals(20, Arrays.stream(rows).filter(row -> row.startsWith("C\t")).count());
		assertEquals(1, Arrays.stream(rows).filter(row -> row.startsWith("O\t")).count());

		double previousBest = Double.POSITIVE_INFINITY;
		int generation = 0;
		for (String row : rows) {
			if (!row.startsWith("G\t")) continue;
			String[] fields = row.split("\t", -1);
			double best = Double.parseDouble(fields[2]);
			double leader = Double.parseDouble(fields[8]);
			assertEquals(++generation, Integer.parseInt(fields[1]));
			assertTrue(best <= previousBest && best <= leader);
			assertEquals(best < previousBest, !fields[7].isEmpty());
			assertEquals(120, fields[10].split("-").length);
			previousBest = best;
		}
		assertEquals(50, generation);
	}

	@Test
	public void populationSnapshotsIncludeEveryIndividualsOrderedUniqueCities() {
		String[] replay = run(42).split("\\R");
		int[] generations = {1, 10, 20, 30, 40, 50};
		int snapshot = 0;
		String[] leader = null;
		for (String row : replay) {
			String[] fields = row.split("\t", -1);
			if (fields[0].equals("G")) leader = fields;
			if (!fields[0].equals("P")) continue;
			assertEquals(generations[snapshot++], Integer.parseInt(fields[1]));
			assertEquals(52, fields.length);
			String orderedLeader = phenotypeLetters(leader[10]);
			boolean includesLeader = false;
			for (int i = 2; i < fields.length; i++) {
				String route = fields[i];
				assertTrue(route.matches("[A-T]*"));
				assertEquals(route.length(), route.chars().distinct().count());
				includesLeader |= route.equals(orderedLeader);
			}
			assertTrue(includesLeader);
		}
		assertEquals(generations.length, snapshot);
	}

	@Test
	public void differentSeedsChangeTheReplay() {
		assertFalse(run(43).equals(run(42)));
	}

	private static String phenotypeLetters(String genome) {
		StringBuilder route = new StringBuilder();
		for (String triplet : genome.split("-")) {
			char letter = triplet.charAt(0);
			if (letter <= 'T' && triplet.charAt(1) == letter && triplet.charAt(2) == letter && route.indexOf(String.valueOf(letter)) < 0) {
				route.append(letter);
			}
		}
		return route.toString();
	}

	private static String run(long seed) {
		Properties settings = new Properties();
		settings.setProperty("NUMBER_OF_CHROMOSOMES_PER_GENERATION", "50");
		settings.setProperty("NUMBER_OF_GENERATIONS_TO_RUN", "50");
		StringWriter replay = new StringWriter();
		new GeneticAlgorithmTravellingSalesman(new Config(settings), new Random(seed),
				new ReplayWriter(new PrintWriter(replay)), false).commenceAlgorithm();
		return replay.toString();
	}
}
