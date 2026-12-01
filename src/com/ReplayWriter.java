package com;

import java.io.PrintWriter;
import java.util.List;
import java.util.function.BiConsumer;

public class ReplayWriter {
	private final PrintWriter output;
	private final int generationDelayMs;

	public ReplayWriter(PrintWriter output) {
		this(output, 0);
	}

	public ReplayWriter(PrintWriter output, int generationDelayMs) {
		this.output = output;
		this.generationDelayMs = generationDelayMs;
	}

	void writeCities(List<ZipLocation> cities) {
		output.println("gats-replay\t3");
		for (ZipLocation city : cities) {
			output.println("C\t" + city.id() + "\t" + city.city() + "\t" + city.state()
					+ "\t" + city.latitude() + "\t" + city.longitude());
		}
	}

	void writeBenchmark(double optimalTourKm, int closedTourScoreAdjustment, String optimalTour) {
		output.println("O\t" + optimalTourKm + "\t" + closedTourScoreAdjustment + "\t" + optimalTour);
	}

	void writeGeneration(int generation, double averageScore, double averageCoverage, int maxCoverage,
			int bestGeneration, Chromosome best, Chromosome leader, double shortestCompleteKm, int shortestCompleteGeneration) {
		String genome = generation == bestGeneration ? best.toString() : "";
		String shortest = shortestCompleteGeneration == 0 ? "" : Double.toString(shortestCompleteKm);
		output.println("G\t" + generation + "\t" + best.getFitnessScore() + "\t" + averageScore
				+ "\t" + averageCoverage + "\t" + maxCoverage + "\t" + best.getRouteDistanceKm() + "\t" + genome
				+ "\t" + leader.getFitnessScore() + "\t" + leader.getRouteDistanceKm() + "\t" + leader
				+ "\t" + shortest + "\t" + shortestCompleteGeneration);
	}

	void writePopulation(int generation, List<Chromosome> population, BiConsumer<Chromosome, StringBuilder> appendPhenotype) {
		StringBuilder row = new StringBuilder(16 + population.size() * 20);
		row.append("P\t").append(generation);
		for (Chromosome chromosome : population) {
			row.append('\t');
			appendPhenotype.accept(chromosome, row);
		}
		output.println(row);
	}

	void awaitNextGeneration() {
		if (generationDelayMs > 0) {
			try {
				Thread.sleep(generationDelayMs);
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException(interrupted);
			}
		}
	}
}
