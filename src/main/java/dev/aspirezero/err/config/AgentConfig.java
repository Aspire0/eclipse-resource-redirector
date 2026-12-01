package dev.aspirezero.err.config;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public record AgentConfig(
		Path mappingFile,
		Path mappedResources
		) {
	public static AgentConfig parse(String args) {
		Map<String, String> options = new HashMap<>();

		if (args != null && !args.isBlank()) {
			for (String part : args.split(",")) {
				String[] pair = part.split("=", 2);

				if (pair.length != 2 || pair[0].isBlank()) {
					throw new IllegalArgumentException("Invalid agent argument: " + part);
				}

				String key = pair[0].trim();
				String value = pair[1].trim();

				if (options.putIfAbsent(key, value) != null) {
					throw new IllegalArgumentException("Duplicate agent argument: " + key);
				}
			}
		}

		Set<String> allowed = Set.of("mappingFile", "mappedResources");

		for (String key : options.keySet()) {
			if (!allowed.contains(key)) {
				throw new IllegalArgumentException("Unknown agent argument: " + key);
			}
		}

		String mappingFile = options.get("mappingFile");
		String mappedResources = options.get("mappedResources");
		if (mappingFile == null || mappingFile.isBlank() || mappedResources == null || mappedResources.isBlank()) {
			throw new IllegalArgumentException("Both mappingFile and mappedResources must be configured");
		}

		try {
			return new AgentConfig(
					Path.of(mappingFile).toAbsolutePath().normalize(),
					Path.of(mappedResources).toAbsolutePath().normalize()
					);
		} catch (InvalidPathException e) {
			throw new IllegalArgumentException("Invalid mappingFile or mappedResources path", e);
		}
	}
}