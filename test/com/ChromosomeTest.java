package com;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;

public class ChromosomeTest {
	@Test
	public void tripletEncodingRoundTripsTheWholeAlphabet() {
		for (int i = 0; i < Gene.TRIPLET_COUNT; i++) {
			assertEquals(i, Gene.encode(Gene.decode((short) i)));
		}
		assertEquals("AAA", Gene.decode((short) 0));
		assertEquals("ZZZ", Gene.decode((short) (Gene.TRIPLET_COUNT - 1)));
	}

	@Test(expected = IllegalArgumentException.class)
	public void rejectsNonTripletGene() {
		Gene.encode("AaA");
	}

	@Test
	public void crossoverCopiesBothParentsAndSupportsEndPoints() {
		Chromosome prefix = chromosome("AAA-BBB-CCC-DDD");
		Chromosome suffix = chromosome("EEE-FFF-GGG-HHH");
		Chromosome child = new Chromosome(prefix, suffix, 2);

		assertEquals(4, child.getLength());
		assertEquals("AAA-BBB-GGG-HHH", child.toString());
		assertEquals(suffix.toString(), new Chromosome(prefix, suffix, 0).toString());
		assertEquals(prefix.toString(), new Chromosome(prefix, suffix, 4).toString());
		child.setGeneAtPosition(Gene.encode("ZZZ"), 0);
		assertEquals("AAA-BBB-CCC-DDD", prefix.toString());
	}

	@Test
	public void shufflingReordersSectionsWithoutLosingOrAddingGenes() {
		Chromosome chromosome = chromosome("AAA-BBB-CCC-DDD-EEE-FFF-AAA");
		String before = chromosome.toString();
		Random random = new Random(42);
		short[] scratch = new short[chromosome.getLength()];
		int changes = 0;

		for (int i = 0; i < 20; i++) {
			chromosome.shuffle(random, scratch, new int[5], new int[4]);
			String after = chromosome.toString();
			assertEquals(Arrays.stream(before.split("-")).sorted().toList(), Arrays.stream(after.split("-")).sorted().toList());
			if (!after.equals(before)) changes++;
		}
		assertTrue(changes > 0);
		assertNotEquals("", chromosome.toString());
	}

	static Chromosome chromosome(String sequence) {
		String[] triplets = sequence.split("-");
		Chromosome chromosome = new Chromosome(triplets.length);
		for (String triplet : triplets) {
			chromosome.addGene(Gene.encode(triplet));
		}
		return chromosome;
	}
}
