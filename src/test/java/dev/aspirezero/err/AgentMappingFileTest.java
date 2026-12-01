package dev.aspirezero.err;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.google.gson.JsonSyntaxException;

class AgentMappingFileTest {
	@Test
	void rejectsJsonNullAndMalformedJson(@TempDir Path tempDir) throws Exception {
		Path nullMappings = Files.writeString(tempDir.resolve("null.json"), "null");
		Path malformedMappings = Files.writeString(tempDir.resolve("malformed.json"), "{");

		assertThrows(IllegalArgumentException.class, () -> loadMappings(nullMappings));
		assertThrows(JsonSyntaxException.class, () -> loadMappings(malformedMappings));
	}

	@Test
	void preservesNullMappingValuesForRegistryValidation(@TempDir Path tempDir) throws Exception {
		Path mappingsFile = Files.writeString(tempDir.resolve("mappings.json"), "{\"replacement.svg\":null}");

		Map<?, ?> mappings = loadMappings(mappingsFile);

		assertTrue(mappings.containsKey("replacement.svg"));
		assertNull(mappings.get("replacement.svg"));
	}

	@Test
	void rejectsMissingAndNonRegularMappingFiles(@TempDir Path tempDir) throws Exception {
		Path missing = tempDir.resolve("missing.json");
		assertThrows(IllegalArgumentException.class, () -> loadMappings(missing));
		assertThrows(IllegalArgumentException.class, () -> loadMappings(tempDir));
	}

	@Test
	void rejectsUnreadableMappingFileWhenFilesystemSupportsPermissionChanges(@TempDir Path tempDir) throws Exception {
		Path mappingsFile = Files.writeString(tempDir.resolve("unreadable.json"), "{}");
		try {
			Files.setPosixFilePermissions(mappingsFile, Set.<PosixFilePermission>of());
		} catch (UnsupportedOperationException | IOException | SecurityException e) {
			Assumptions.assumeTrue(false, "POSIX permissions are unavailable: " + e.getMessage());
			return;
		}
		Assumptions.assumeTrue(!Files.isReadable(mappingsFile), "The current user can still read the permission restricted file");

		assertThrows(IllegalArgumentException.class, () -> loadMappings(mappingsFile));
	}

	private static Map<?, ?> loadMappings(Path path) {
		try {
			Method method = Agent.class.getDeclaredMethod("loadMappings", Path.class);
			method.setAccessible(true);
			return (Map<?, ?>) method.invoke(null, path);
		} catch (InvocationTargetException e) {
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException runtimeException) {
				throw runtimeException;
			}
			throw new IllegalStateException(cause);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
