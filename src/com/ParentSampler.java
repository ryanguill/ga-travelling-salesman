package com;

import java.util.List;
import java.util.random.RandomGenerator;

final class ParentSampler {
	private final double[] cumulativeWeights;
	private final double totalWeight;

	ParentSampler(List<Chromosome> survivors, Config config) {
		cumulativeWeights = new double[survivors.size()];
		// The survivors are sorted by fitness. Keep the original scale unless a
		// large duplicate penalty would give the worst survivor zero weight.
		double offset = Math.max(1_000_000.0, survivors.get(survivors.size() - 1).getFitnessScore() + 1);
		double cumulative = 0;
		for (int i = 0; i < survivors.size(); i++) {
			int bonus = switch (i) {
				case 0 -> config.getSUPER_INDIVIDUAL_BONUS_FIRST();
				case 1 -> config.getSUPER_INDIVIDUAL_BONUS_SECOND();
				case 2 -> config.getSUPER_INDIVIDUAL_BONUS_THIRD();
				default -> 0;
			};
			cumulative += offset - survivors.get(i).getFitnessScore() + bonus;
			cumulativeWeights[i] = cumulative;
		}
		totalWeight = cumulative;
	}

	int pick(RandomGenerator random) {
		return findParent(random.nextDouble(totalWeight));
	}

	int pickOther(RandomGenerator random, int excluded) {
		double start = excluded == 0 ? 0 : cumulativeWeights[excluded - 1];
		double end = cumulativeWeights[excluded];
		double ticket = random.nextDouble(totalWeight - (end - start));
		if (ticket >= start) {
			ticket = Math.min(end + (ticket - start), Math.nextDown(totalWeight));
		}
		return findParent(ticket);
	}

	private int findParent(double ticket) {
		int low = 0;
		int high = cumulativeWeights.length - 1;
		while (low < high) {
			int middle = (low + high) >>> 1;
			if (ticket < cumulativeWeights[middle]) {
				high = middle;
			} else {
				low = middle + 1;
			}
		}
		return low;
	}
}
