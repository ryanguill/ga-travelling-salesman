import com.Config;
import com.Experiment;
import com.GeneticAlgorithmTravellingSalesman;
import java.util.Locale;
import java.util.Properties;
import java.util.Random;

public class CompareExperiments {
	public static void main(String[] args) {
		int runs = args.length == 0 ? 8 : Integer.parseInt(args[0]);
		if (runs < 1) {
			throw new IllegalArgumentException("The number of seeds must be positive.");
		}
		Config warmup = workload(500);
		Experiment[] experiments = Experiment.values();
		for (Experiment experiment : experiments) {
			new GeneticAlgorithmTravellingSalesman(warmup, new Random(41), null, false, experiment).run(false);
		}

		Config workload = workload(5000);
		System.out.println("seed,experiment,first_complete_generation,shortest_complete_km,first_optimal_generation,solver_seconds");
		for (int trial = 0; trial < runs; trial++) {
			long seed = 42L + trial;
			for (int i = 0; i < experiments.length; i++) {
				Experiment experiment = experiments[(trial + i) % experiments.length];
				long start = System.nanoTime();
				var result = new GeneticAlgorithmTravellingSalesman(workload, new Random(seed), null, false, experiment).run(false);
				double seconds = (System.nanoTime() - start) / 1e9;
				System.out.printf(Locale.ROOT, "%d,%s,%d,%.6f,%d,%.4f%n",
						seed, experiment.id(), result.firstCompleteGeneration(), result.shortestCompleteTourKm(),
						result.firstOptimalGeneration(), seconds);
			}
		}
	}

	private static Config workload(int generations) {
		Properties properties = new Properties();
		properties.setProperty("NUMBER_OF_CHROMOSOMES_PER_GENERATION", "1000");
		properties.setProperty("NUMBER_OF_GENERATIONS_TO_RUN", Integer.toString(generations));
		return new Config(properties);
	}
}
