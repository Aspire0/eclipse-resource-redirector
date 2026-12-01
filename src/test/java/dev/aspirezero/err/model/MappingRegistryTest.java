package dev.aspirezero.err.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.aspirezero.err.advice.BundleGetEntryAdvice;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.matcher.ElementMatchers;

class MappingRegistryTest {
	@BeforeEach
	@AfterEach
	void resetRegistry() throws Exception {
		setRegistryField("MAPPINGS", null);
		setRegistryField("MAPPED_RESOURCES_ROOT", null);
	}

	private static void setRegistryField(String name, Object value) throws Exception {
		Field field = MappingRegistry.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(null, value);
	}

	@Test
	void resolvesBundleNameRepeatedlyAndFallsBackForUnsupportedObjects() {
		var bundle = new TestBundleImpl();

		assertEquals("org.example.bundle", BundleSymbolicNameResolver.getSymbolicName(bundle));
		assertEquals("org.example.bundle", BundleSymbolicNameResolver.getSymbolicName(bundle));
		assertNull(BundleSymbolicNameResolver.getSymbolicName(new Object()));
		assertNull(BundleSymbolicNameResolver.getSymbolicName(null));
	}

	@Test
	void resolvesOnlyExistingResourcesInsideConfiguredDirectory(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		Path replacement = Files.writeString(mappedResources.resolve("replacement.svg"), "mapped-content");

		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
				Map.of("../outside.svg", List.of("org.example.bundle/icons/original.svg")), mappedResources));

		MappingRegistry.initializeMappings(Map.of(
				"replacement.svg", List.of("org.example.bundle/icons/original.svg"),
				"not-created.svg", List.of("org.example.bundle/icons/missing.svg")), mappedResources);

		var mappedUrl = MappingRegistry.getMappedResource("org.example.bundle", "icons/original.svg");
		assertNotNull(mappedUrl);
		assertEquals(replacement.toRealPath().toUri().toURL(), mappedUrl);
		assertNull(MappingRegistry.getMappedResource("org.example.bundle", "icons/missing.svg"));
		assertNull(MappingRegistry.getMappedResource("org.example.bundle", "icons/unmapped.svg"));

		Class<?> advisedType = new ByteBuddy()
				.redefine(TestBundleImpl.class)
				.visit(Advice.to(BundleGetEntryAdvice.class).on(ElementMatchers.named("getEntry")))
				.make()
				.load(TestBundleImpl.class.getClassLoader(), ClassLoadingStrategy.Default.CHILD_FIRST)
				.getLoaded();
		Object bundle = advisedType.getConstructor().newInstance();
		var getEntry = advisedType.getMethod("getEntry", String.class);

		assertEquals(mappedUrl, getEntry.invoke(bundle, "icons/original.svg"));
		assertEquals(new URL("file:/original/icons/missing.svg"), getEntry.invoke(bundle, "icons/missing.svg"));
		assertEquals(new URL("file:/original/icons/unmapped.svg"), getEntry.invoke(bundle, "icons/unmapped.svg"));
	}

	@Test
	void rejectsNullAndMalformedMappingData(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		assertThrows(NullPointerException.class, () -> MappingRegistry.initializeMappings(null, mappedResources));
		assertThrows(NullPointerException.class, () -> MappingRegistry.initializeMappings(Map.of(), null));

		Map<String, List<String>> nullReplacement = new HashMap<>();
		nullReplacement.put(null, List.of("org.example.bundle/resource.svg"));
		assertThrows(NullPointerException.class, () -> MappingRegistry.initializeMappings(nullReplacement, mappedResources));
		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
				Map.of(" ", List.of("org.example.bundle/resource.svg")), mappedResources));
		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
				Map.of("replacement.svg", List.of("/resource.svg")), mappedResources));

		Map<String, List<String>> nullSources = new HashMap<>();
		nullSources.put("replacement.svg", null);
		assertThrows(NullPointerException.class, () -> MappingRegistry.initializeMappings(nullSources, mappedResources));
		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
				Map.of("replacement.svg", List.of("org.example.bundle/")), mappedResources));
		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
				Map.of("replacement.svg", Arrays.asList((String) null)), mappedResources));
	}

	@Test
	void lastMappingWinsWhenSeveralReplacementsTargetTheSameSource(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		Path firstReplacement = Files.writeString(mappedResources.resolve("first.svg"), "first");
		Path lastReplacement = Files.writeString(mappedResources.resolve("last.svg"), "last");
		Map<String, List<String>> mappings = new LinkedHashMap<>();
		mappings.put("first.svg", List.of("org.example.bundle/icon.svg"));
		mappings.put("last.svg", List.of("org.example.bundle/icon.svg"));

		MappingRegistry.initializeMappings(mappings, mappedResources);

		assertEquals(lastReplacement.toRealPath().toUri().toURL(), MappingRegistry.getMappedResource("org.example.bundle", "icon.svg"));
		assertTrue(Files.exists(firstReplacement));
	}

	@Test
	void rejectsSymlinkThatResolvesOutsideTheConfiguredDirectory(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		Path outsideFile = Files.writeString(tempDir.resolve("outside.svg"), "outside");
		Path link = mappedResources.resolve("linked.svg");
		try {
			Files.createSymbolicLink(link, outsideFile);
		} catch (UnsupportedOperationException | IOException | SecurityException e) {
			Assumptions.assumeTrue(false, "Symbolic links are unavailable: " + e.getMessage());
			return;
		}

		MappingRegistry.initializeMappings(Map.of("linked.svg", List.of("org.example.bundle/icon.svg")), mappedResources);

		assertNull(MappingRegistry.getMappedResource("org.example.bundle", "icon.svg"));
	}

	@Test
	void acceptsSlashSeparatedRelativePathsOnEveryPlatform(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		Path nested = Files.createDirectory(mappedResources.resolve("nested"));
		Path replacement = Files.writeString(nested.resolve("replacement.svg"), "mapped");

		MappingRegistry.initializeMappings(Map.of("nested/replacement.svg", List.of("org.example.bundle/icon.svg")), mappedResources);

		assertEquals(replacement.toRealPath().toUri().toURL(), MappingRegistry.getMappedResource("org.example.bundle", "icon.svg"));
	}

	@Test
	void handlesDriveAndBackslashPathsAccordingToTheHostPlatform(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		String drivePath = "C:/outside.svg";
		if (Path.of(drivePath).isAbsolute()) {
			assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
					Map.of(drivePath, List.of("org.example.bundle/drive.svg")), mappedResources));
		} else {
			MappingRegistry.initializeMappings(Map.of(drivePath, List.of("org.example.bundle/drive.svg")), mappedResources);
			assertNull(MappingRegistry.getMappedResource("org.example.bundle", "drive.svg"));
		}

		resetRegistry();
		String backslashTraversal = "..\\outside.svg";
		if (Path.of(backslashTraversal).getNameCount() > 1) {
			assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(
					Map.of(backslashTraversal, List.of("org.example.bundle/backslash.svg")), mappedResources));
		} else {
			MappingRegistry.initializeMappings(Map.of(backslashTraversal, List.of("org.example.bundle/backslash.svg")), mappedResources);
			assertNull(MappingRegistry.getMappedResource("org.example.bundle", "backslash.svg"));
		}
	}

	@Test
	void rejectsMissingOrNonDirectoryMappingRoots(@TempDir Path tempDir) throws Exception {
		Path missing = tempDir.resolve("missing");
		Path file = Files.writeString(tempDir.resolve("not-a-directory"), "content");
		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(Map.of(), missing));
		assertThrows(IllegalArgumentException.class, () -> MappingRegistry.initializeMappings(Map.of(), file));
	}

	@Test
	void returnsNullForAnUnreadableReplacement(@TempDir Path tempDir) throws Exception {
		Path mappedResources = Files.createDirectory(tempDir.resolve("mapped"));
		Path replacement = Files.writeString(mappedResources.resolve("replacement.svg"), "mapped");
		MappingRegistry.initializeMappings(Map.of("replacement.svg", List.of("org.example.bundle/icon.svg")), mappedResources);
		try {
			Files.setPosixFilePermissions(replacement, Set.of(PosixFilePermission.OWNER_WRITE));
		} catch (UnsupportedOperationException | IOException | SecurityException e) {
			Assumptions.assumeTrue(false, "POSIX permissions are unavailable: " + e.getMessage());
			return;
		}
		Assumptions.assumeTrue(!Files.isReadable(replacement), "The current user can still read the permission restricted file");

		assertNull(MappingRegistry.getMappedResource("org.example.bundle", "icon.svg"));
	}

	public static class TestBundleImpl implements org.osgi.framework.Bundle {
		@Override
		public String getSymbolicName() {
			return "org.example.bundle";
		}

		@Override
		public URL getEntry(String path) {
			try {
				return new URL("file:/original/" + path);
			} catch (MalformedURLException e) {
				throw new IllegalArgumentException(e);
			}
		}
	}
}