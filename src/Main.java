import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.Random;

import com.Config;
import com.Experiment;
import com.GeneticAlgorithmTravellingSalesman;
import com.ReplayWriter;

public class Main {

	private static final String propertiesFileName = "gats.properties";
	private static final String appDirectoryName = "gats"; // you can change this
															// to .gats to make
															// the directory
															// hidden.

	public static void main(String[] args) throws IOException {
		boolean live = args.length == 1 && args[0].equals("--live");
		if (!live && args.length != 0 && (args.length != 2 || !args[0].equals("--replay"))) {
			System.err.println("Usage: java [-Dgats.seed=42] [-Dgats.experiment=baseline|fitness|inversion|tournament] -cp <classes> Main [--replay <file> | --live]");
			System.exit(2);
		}
		Experiment experiment = Experiment.fromId(System.getProperty("gats.experiment", "baseline"));
		String seed = System.getProperty("gats.seed");
		Random random = seed == null ? new Random() : new Random(Long.parseLong(seed));

		File settingsDirectory = getSettingsDirectory();
		if (live) {
			Config config = new Config(readProperties(settingsDirectory));
			PrintWriter output = new PrintWriter(System.out, true);
			ReplayWriter replay = new ReplayWriter(output, 25);
			new GeneticAlgorithmTravellingSalesman(config, random, replay, false, experiment).commenceAlgorithm();
			return;
		}

		Properties properties;

		Config config;

		if (doesPropertiesFileExist(settingsDirectory)) {
			System.out.println("Reading existing properties file: ");
			System.out.println();
			properties = readProperties(settingsDirectory);
			config = new Config(properties);
		} else {
			System.out
					.println("Properties file not found / Creating default properties file: ");
			System.out.println();

			config = new Config(null);

			writeProperties(settingsDirectory, config.createPropertiesFile());
			properties = readProperties(settingsDirectory);
		}

		for (String key : properties.stringPropertyNames()) {
			String value = properties.getProperty(key);
			System.out.println(key + " => " + value);
		}

		System.out.println();
		System.out.println("Simulation will commence in... ");

		// wait for 5 seconds
		for (int i = 5; i >= 0; i--) {
			try {
				Thread.sleep(1000);
			} catch (InterruptedException e) {

			}

			System.out.print(i + "... ");
		}

		if (args.length == 0) {
			new GeneticAlgorithmTravellingSalesman(config, random, null, true, experiment).commenceAlgorithm();
		} else {
			try (PrintWriter output = new PrintWriter(Files.newBufferedWriter(
					Paths.get(args[1]), StandardCharsets.UTF_8))) {
				new GeneticAlgorithmTravellingSalesman(config, random, new ReplayWriter(output), true, experiment).commenceAlgorithm();
				if (output.checkError()) {
					throw new IOException("Could not write replay to " + args[1]);
				}
			}
		}

		System.out.println();

		for (String key : properties.stringPropertyNames()) {
			String value = properties.getProperty(key);
			System.out.println(key + " => " + value);
		}

	}

	private static File getSettingsDirectory() {

		String userHome = System.getProperty("user.home");

		if (userHome == null) {
			throw new IllegalStateException("user.home == null");
		}

		File home = new File(userHome);
		File settingsDirectory = new File(home, appDirectoryName);
		if (!settingsDirectory.exists()) {
			if (!settingsDirectory.mkdir()) {
				throw new IllegalStateException(settingsDirectory.toString());
			}
		}

		return settingsDirectory;

	}

	private static boolean doesPropertiesFileExist(File settingsDirectory) {

		System.out.println("Properties File Location: "
				+ settingsDirectory.toString() + "/" + propertiesFileName);

		File propFile = new File(settingsDirectory.toString() + "/"
				+ propertiesFileName);

		return propFile.exists();

	}

	private static Properties readProperties(File settingsDirectory) {

		Properties prop = new Properties();

		try {
			prop.load(new FileInputStream(settingsDirectory.toString() + "/"
					+ propertiesFileName));
		} catch (IOException e) {

		}

		return prop;

	}

	private static void writeProperties(File settingsDirectory, Properties prop) {

		try {
			prop.store(new FileOutputStream(settingsDirectory.toString() + "/"
					+ propertiesFileName), null);
		} catch (IOException e) {

		}

	}

}
