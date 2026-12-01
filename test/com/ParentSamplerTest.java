package com;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;
import org.junit.Test;

public class ParentSamplerTest {
	@Test
	public void preservesWeightDifferencesAndRankBonusesInsideTheSameOldTicketBucket() {
		List<Chromosome> survivors = new ArrayList<>();
		for (int i = 0; i < 2500; i++) {
			survivors.add(scored(90_000 + i));
		}
		ParentSampler sampler = new ParentSampler(survivors, new Config(null));
		double firstWeight = 920_000;
		double secondWeight = 914_999;
		double thirdWeight = 910_998;

		assertEquals(0, sampler.pick(ticket(firstWeight - 0.5)));
		assertEquals(1, sampler.pick(ticket(firstWeight)));
		assertEquals(2, sampler.pick(ticket(firstWeight + secondWeight)));
		assertEquals(3, sampler.pick(ticket(firstWeight + secondWeight + thirdWeight)));
	}

	@Test
	public void secondDrawSkipsOnlyTheExcludedParentsInterval() {
		ParentSampler sampler = new ParentSampler(List.of(scored(90_000), scored(95_000), scored(100_000)), new Config(null));

		assertEquals(0, sampler.pickOther(ticket(919_999.5), 1));
		assertEquals(2, sampler.pickOther(ticket(920_000), 1));
		assertEquals(1, sampler.pickOther(ticket(0), 0));
		assertEquals(0, sampler.pickOther(ticket(0), 2));

		Random random = new Random(42);
		for (int i = 0; i < 200; i++) {
			int first = sampler.pick(random);
			assertNotEquals(first, sampler.pickOther(random, first));
		}
	}

	@Test
	public void scoresAboveLegacyOffsetStillHavePositiveWeights() {
		ParentSampler sampler = new ParentSampler(
				List.of(scored(2_000_000), scored(9_000_000), scored(10_000_000), scored(12_000_000)),
				new Config(null));
		RandomGenerator lastTicket = new Random(1) {
			@Override
			public double nextDouble(double bound) {
				return Math.nextDown(bound);
			}
		};
		assertEquals(3, sampler.pick(lastTicket));
		assertEquals(2, sampler.pickOther(lastTicket, 3));
		assertEquals(3, sampler.pickOther(lastTicket, 2));
	}

	private static Chromosome scored(double fitness) {
		Chromosome chromosome = new Chromosome(0);
		chromosome.setFitness(fitness, 0, 0, 0);
		return chromosome;
	}

	private static RandomGenerator ticket(double ticket) {
		return new Random(1) {
			@Override
			public double nextDouble(double bound) {
				assertTrue(ticket >= 0 && ticket < bound);
				return ticket;
			}
		};
	}
}
