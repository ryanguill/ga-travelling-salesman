package com;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class FitnessScoringTest {
	@Test
	public void preservesLegacyFitnessAndKeepsFirstCityOccurrencesInOrder() {
		Chromosome chromosome = ChromosomeTest.chromosome("ZZZ-AAA-BBB-AAA-CCC");
		GeneticAlgorithmTravellingSalesman algorithm = new GeneticAlgorithmTravellingSalesman(new Config(null));

		algorithm.scoreChromosomeFitness(chromosome);
		algorithm.scoreChromosomeFitness(chromosome);

		double weightedDistance = 19 * 5000;
		weightedDistance -= 5000;
		weightedDistance += ZipLocation.getLatLongDistance(35.15, -90.05, 36.17208, -115.12237);
		weightedDistance -= 5000;
		weightedDistance += ZipLocation.getLatLongDistance(34.088808, -118.40612, 35.15, -90.05);
		weightedDistance -= 5000;
		weightedDistance += ZipLocation.getLatLongDistance(36.17208, -115.12237, 34.088808, -118.40612);

		assertEquals("AAA-BBB-CCC", algorithm.phenotypeToString(chromosome));
		assertEquals(3, chromosome.getLocationsFound());
		assertEquals(weightedDistance, chromosome.getTotalDistance(), 0);
		assertEquals(weightedDistance + 17 * 1000 + 5000, chromosome.getFitnessScore(), 0);
	}

	@Test
	public void preservesMissingCityPenaltyWhenThereIsNoClosedTour() {
		GeneticAlgorithmTravellingSalesman algorithm = new GeneticAlgorithmTravellingSalesman(new Config(null));
		Chromosome emptyRoute = ChromosomeTest.chromosome("ZZZ");
		Chromosome oneStop = ChromosomeTest.chromosome("AAA");

		algorithm.scoreChromosomeFitness(emptyRoute);
		algorithm.scoreChromosomeFitness(oneStop);

		assertEquals(115000, emptyRoute.getFitnessScore(), 0);
		assertEquals(114000, oneStop.getFitnessScore(), 0);
		assertEquals(95000, oneStop.getTotalDistance(), 0);
	}

	@Test
	public void exactReferenceRouteVisitsAllCitiesAndHasExpectedClosedTourLength() {
		String route = GeneticAlgorithmTravellingSalesman.OPTIMAL_TOUR;
		Chromosome chromosome = new Chromosome(route.length());
		for (char city : route.toCharArray()) {
			chromosome.addGene(Gene.encode(String.valueOf(city).repeat(3)));
		}
		GeneticAlgorithmTravellingSalesman algorithm = new GeneticAlgorithmTravellingSalesman(new Config(null));

		algorithm.scoreChromosomeFitness(chromosome);

		assertEquals(20, chromosome.getLocationsFound());
		assertEquals(GeneticAlgorithmTravellingSalesman.OPTIMAL_TOUR_KM, chromosome.getRouteDistanceKm(), 1e-6);
		assertEquals(chromosome.getRouteDistanceKm() - 5000, chromosome.getFitnessScore(), 1e-6);
	}
}
