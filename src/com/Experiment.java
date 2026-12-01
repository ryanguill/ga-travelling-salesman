package com;

public enum Experiment {
	BASELINE("baseline"),
	FITNESS("fitness"),
	INVERSION("inversion"),
	TOURNAMENT("tournament");

	private final String id;

	Experiment(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	public static Experiment fromId(String id) {
		for (Experiment experiment : values()) {
			if (experiment.id.equals(id)) {
				return experiment;
			}
		}
		throw new IllegalArgumentException("Unknown experiment: " + id);
	}
}
