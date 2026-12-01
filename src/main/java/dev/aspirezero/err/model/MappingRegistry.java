package dev.aspirezero.err.model;

import java.io.IOException;
import java.net.URL;
import java.nio.file.InvalidPathException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class MappingRegistry {

	private static volatile Map<EclipseResource, Path> MAPPINGS;
	private static volatile Path MAPPED_RESOURCES_ROOT;

	private MappingRegistry() {}
	
	public static synchronized void initializeMappings(Map<String, List<String>> replacements, Path mappedResourcesRoot) {
		if(MAPPINGS != null) {
			throw new IllegalStateException("Mappings have already been initialized");
		}
		
		Objects.requireNonNull(replacements, "replacements");
		Objects.requireNonNull(mappedResourcesRoot, "mappedResourcesRoot");
		Path root;
		try {
			root = mappedResourcesRoot.toRealPath();
		} catch (IOException e) {
			throw new IllegalArgumentException("Unable to resolve mapped resources directory: " + mappedResourcesRoot, e);
		}
		if (!Files.isDirectory(root) || !Files.isReadable(root)) {
			throw new IllegalArgumentException("Mapped resources path must be a readable directory: " + root);
		}

		Map<EclipseResource, Path> resolvedMappings = new HashMap<>();
		for (var replacementMapping : replacements.entrySet()) {
			String replacement = Objects.requireNonNull(replacementMapping.getKey(), "replacement resource");
			if (replacement.isBlank()) {
				throw new IllegalArgumentException("Mapped resource path must not be blank");
			}
			List<String> sourceResources = Objects.requireNonNull(replacementMapping.getValue(), "source resources");
			Path relativePath;
			try {
				relativePath = Path.of(replacement.replace('/', java.io.File.separatorChar));
			} catch (InvalidPathException e) {
				throw new IllegalArgumentException("Invalid mapped resource path: " + replacement, e);
			}
			if (relativePath.isAbsolute()) {
				throw new IllegalArgumentException("Mapped resource path must be relative: " + replacement);
			}
			Path resolvedPath = root.resolve(relativePath).normalize();
			if (!resolvedPath.startsWith(root)) {
				throw new IllegalArgumentException("Mapped resource path escapes mapped resources directory: " + replacement);
			}
			for (String sourceResource : sourceResources) {
				int separator = sourceResource == null ? -1 : sourceResource.indexOf('/');
				if (separator <= 0 || separator == sourceResource.length() - 1 || normalizeResourcePath(sourceResource.substring(separator + 1)).isEmpty()) {
					throw new IllegalArgumentException("Invalid Eclipse resource path: " + sourceResource);
				}
				String bundleName = sourceResource.substring(0, separator);
				String resourcePath = normalizeResourcePath(sourceResource.substring(separator + 1));
				resolvedMappings.put(new EclipseResource(bundleName, resourcePath), resolvedPath);
			}
		}
		MAPPED_RESOURCES_ROOT = root;
		MAPPINGS = Map.copyOf(resolvedMappings);
	}

	public static URL getMappedResource(String bundleName, String resourcePath) {
		if (bundleName == null || resourcePath == null) {
			return null;
		}
		Map<EclipseResource, Path> mappings = MAPPINGS;
		Path root = MAPPED_RESOURCES_ROOT;
		if (mappings == null || root == null) {
			return null;
		}
		Path replacement = mappings.get(new EclipseResource(bundleName, normalizeResourcePath(resourcePath)));
		if (replacement == null) {
			return null;
		}
		try {
			if (!Files.isRegularFile(replacement) || !Files.isReadable(replacement)) {
				return null;
			}
			Path realReplacement = replacement.toRealPath();
			if (!realReplacement.startsWith(root)) {
				return null;
			}
			return realReplacement.toUri().toURL();
		} catch (IOException | SecurityException e) {
			return null;
		}
	}

	private static String normalizeResourcePath(String resourcePath) {
		int firstNonSlash = 0;
		while (firstNonSlash < resourcePath.length() && resourcePath.charAt(firstNonSlash) == '/') {
			firstNonSlash++;
		}
		return resourcePath.substring(firstNonSlash);
	}
}