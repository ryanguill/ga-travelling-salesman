package com;

public record Gene(String value) {
	private static final int ALPHABET_SIZE = 26;
	static final int TRIPLET_COUNT = ALPHABET_SIZE * ALPHABET_SIZE * ALPHABET_SIZE;
	private static final String[] TRIPLETS = triplets();

	public String getValue() {
		return value;
	}

	@Override
	public String toString() {
		return value;
	}

	static short encode(String triplet) {
		if (triplet.length() != 3) {
			throw new IllegalArgumentException("Expected a three-letter gene");
		}
		int code = 0;
		for (int i = 0; i < 3; i++) {
			int letter = triplet.charAt(i) - 'A';
			if (letter < 0 || letter >= ALPHABET_SIZE) {
				throw new IllegalArgumentException("Expected an uppercase gene");
			}
			code = code * ALPHABET_SIZE + letter;
		}
		return (short) code;
	}

	static String decode(short code) {
		return TRIPLETS[code];
	}

	private static String[] triplets() {
		String[] triplets = new String[TRIPLET_COUNT];
		int code = 0;
		for (char first = 'A'; first <= 'Z'; first++) {
			for (char second = 'A'; second <= 'Z'; second++) {
				for (char third = 'A'; third <= 'Z'; third++) {
					triplets[code++] = new String(new char[] { first, second, third });
				}
			}
		}
		return triplets;
	}
}
