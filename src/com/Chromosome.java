package com;

import java.util.random.RandomGenerator;

final class Chromosome implements Comparable<Chromosome> {
	private final short[] genes;
	private int length;
	private double fitnessScore = -1;
	private int locationsFound;
	private double totalDistance = -1;
	private double routeDistanceKm;

	Chromosome(int capacity) {
		genes = new short[capacity];
	}

	Chromosome(Chromosome prefix, Chromosome suffix, int crossoverPoint) {
		this(prefix.length);
		length = prefix.length;
		System.arraycopy(prefix.genes, 0, genes, 0, crossoverPoint);
		System.arraycopy(suffix.genes, crossoverPoint, genes, crossoverPoint, length - crossoverPoint);
	}

	int getLength() {
		return length;
	}

	void addGene(short gene) {
		genes[length++] = gene;
	}

	void setGeneAtPosition(short gene, int position) {
		genes[position] = gene;
	}

	short getGeneAtPosition(int position) {
		return genes[position];
	}

	void setFitness(double fitnessScore, int locationsFound, double totalDistance, double routeDistanceKm) {
		this.fitnessScore = fitnessScore;
		this.locationsFound = locationsFound;
		this.totalDistance = totalDistance;
		this.routeDistanceKm = routeDistanceKm;
	}

	double getFitnessScore() {
		return fitnessScore;
	}

	int getLocationsFound() {
		return locationsFound;
	}

	double getTotalDistance() {
		return totalDistance;
	}

	double getRouteDistanceKm() {
		return routeDistanceKm;
	}

	void shuffle(RandomGenerator random, short[] scratch, int[] cuts, int[] sections) {
		cuts[0] = 0;
		cuts[1] = random.nextInt(length - 3);
		cuts[2] = random.nextInt(cuts[1] + 1, length - 2);
		cuts[3] = random.nextInt(cuts[2] + 1, length - 1);
		cuts[4] = length;

		for (int i = 0; i < sections.length; i++) {
			sections[i] = i;
		}
		int destination = 0;
		for (int remaining = sections.length; remaining > 0; remaining--) {
			int pick = random.nextInt(remaining);
			int section = sections[pick];
			sections[pick] = sections[remaining - 1];
			int size = cuts[section + 1] - cuts[section];
			System.arraycopy(genes, cuts[section], scratch, destination, size);
			destination += size;
		}
		System.arraycopy(scratch, 0, genes, 0, length);
	}

	@Override
	public int compareTo(Chromosome other) {
		return Double.compare(fitnessScore, other.fitnessScore);
	}

	@Override
	public String toString() {
		StringBuilder output = new StringBuilder(length * 4);
		for (int i = 0; i < length; i++) {
			if (i > 0) {
				output.append('-');
			}
			output.append(Gene.decode(genes[i]));
		}
		return output.toString();
	}
}
