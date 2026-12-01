package dev.aspirezero.err.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class AgentConfigTest {

	@Test
	void parsesAndNormalizesRequiredPaths() {
		AgentConfig config = AgentConfig.parse("mappingFile=./config/map.json,mappedResources=./resources");

		assertEquals(Path.of("./config/map.json").toAbsolutePath().normalize(), config.mappingFile());
		assertEquals(Path.of("./resources").toAbsolutePath().normalize(), config.mappedResources());
	}

	@Test
	void requiresBothResourcePaths() {
		assertThrows(IllegalArgumentException.class, () -> AgentConfig.parse("mappingFile=map.json"));
		assertThrows(IllegalArgumentException.class, () -> AgentConfig.parse("mappedResources=resources"));
	}

	@Test
	void rejectsUnknownArguments() {
		assertThrows(IllegalArgumentException.class, () -> AgentConfig.parse("mappingFile=map.json,mappedResources=resources,unexpected=value"));
	}
}