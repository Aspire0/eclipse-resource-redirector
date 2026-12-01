package dev.aspirezero.err;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import dev.aspirezero.err.advice.BundleGetEntryAdvice;
import dev.aspirezero.err.advice.BundleGetResourceAdvice;
import dev.aspirezero.err.config.AgentConfig;
import dev.aspirezero.err.model.BundleSymbolicNameResolver;
import dev.aspirezero.err.model.EclipseResource;
import dev.aspirezero.err.model.MappingRegistry;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.dynamic.loading.ClassInjector;
import net.bytebuddy.matcher.ElementMatchers;


public class Agent {
	private static final Logger LOGGER = Logger.getLogger(Agent.class.getName());
	
	public static void premain(String agentArgs, Instrumentation inst) {
		LOGGER.info(() -> "Agent started with args: " + agentArgs);
		AgentConfig config = AgentConfig.parse(agentArgs);
		Map<String, List<String>> replacements = loadMappings(config.mappingFile());
		initByteBuddy(inst);
		initializeBootstrapRegistry(replacements, config.mappedResources());
		installTransformerOnEclipseTarget(inst);
	}

	private static Map<String, List<String>> loadMappings(Path mappingFile) {
		if (!Files.isRegularFile(mappingFile) || !Files.isReadable(mappingFile)) {
			throw new IllegalArgumentException("Mapping file must be a readable regular file: " + mappingFile);
		}
		var mappingType = new TypeToken<Map<String, List<String>>>() {}.getType();
		try (var reader = Files.newBufferedReader(mappingFile, StandardCharsets.UTF_8)) {
			Map<String, List<String>> mappings = new Gson().fromJson(reader, mappingType);
			if (mappings == null) {
				throw new IllegalArgumentException("Mapping file must contain a JSON object: " + mappingFile);
			}
			return mappings;
		} catch (IOException e) {
			throw new UncheckedIOException("Unable to read mapping file: " + mappingFile, e);
		}
	}

	private static void initializeBootstrapRegistry(Map<String, List<String>> replacements, Path mappedResources) {
		try {
			Class<?> registry = Class.forName(MappingRegistry.class.getName(), true, null);
			Method initialize = registry.getMethod("initializeMappings", Map.class, Path.class);
			initialize.invoke(null, replacements, mappedResources);
		} catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException e) {
			throw new IllegalStateException("Unable to initialize the bootstrap mapping registry", e);
		} catch (InvocationTargetException e) {
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException runtimeException) {
				throw runtimeException;
			}
			throw new IllegalStateException("Unable to initialize the bootstrap mapping registry", cause);
		}
	}

	private static void initByteBuddy(Instrumentation inst) {
		try {
			File temp = Files.createTempDirectory("agent-libs").toFile();
			temp.deleteOnExit();
			
			ClassInjector.UsingInstrumentation.of(temp, ClassInjector.UsingInstrumentation.Target.BOOTSTRAP, inst)
			.inject(Map.of(
					new TypeDescription.ForLoadedType(BundleGetResourceAdvice.class), 
					ClassFileLocator.ForClassLoader.read(BundleGetResourceAdvice.class),
					new TypeDescription.ForLoadedType(BundleGetEntryAdvice.class), 
					ClassFileLocator.ForClassLoader.read(BundleGetEntryAdvice.class),
					new TypeDescription.ForLoadedType(EclipseResource.class),
					ClassFileLocator.ForClassLoader.read(EclipseResource.class),
					new TypeDescription.ForLoadedType(BundleSymbolicNameResolver.class),
					ClassFileLocator.ForClassLoader.read(BundleSymbolicNameResolver.class),
					new TypeDescription.ForLoadedType(BundleSymbolicNameResolver.AccessorCache.class),
					ClassFileLocator.ForClassLoader.read(BundleSymbolicNameResolver.AccessorCache.class),
					new TypeDescription.ForLoadedType(MappingRegistry.class),
					ClassFileLocator.ForClassLoader.read(MappingRegistry.class)
					));

			LOGGER.fine("Byte Buddy successfully initialized");
		} catch (IOException e) {
			throw new IllegalStateException("Unable to inject Byte Buddy advice and mapping helpers into the bootstrap class loader", e);
		}
	}
	

	private static void installTransformerOnEclipseTarget(Instrumentation inst) {
		new AgentBuilder.Default()
		.with(new AgentBuilder.InstallationListener.Adapter() {
			@Override
			public void onBeforeInstall(Instrumentation instrumentation, net.bytebuddy.agent.builder.ResettableClassFileTransformer transformer) {
				LOGGER.fine(() -> "Installing Byte Buddy transformer: " + transformer);
			}

			@Override
			public void onInstall(Instrumentation instrumentation, net.bytebuddy.agent.builder.ResettableClassFileTransformer transformer) {
				LOGGER.info("Byte Buddy transformer installed");
			}

			@Override
			public Throwable onError(Instrumentation instrumentation, net.bytebuddy.agent.builder.ResettableClassFileTransformer transformer, Throwable error) {
				LOGGER.log(Level.SEVERE, "Byte Buddy transformer installation failed", error);
				return error;
			}

			@Override
			public void onReset(Instrumentation instrumentation, net.bytebuddy.agent.builder.ResettableClassFileTransformer transformer) {
				LOGGER.fine("Byte Buddy transformer reset");
			}
		})
		.with(AgentBuilder.RedefinitionStrategy.RETRANSFORMATION)
		.with(AgentBuilder.TypeStrategy.Default.REDEFINE)
		.with(AgentBuilder.PoolStrategy.Default.EXTENDED)
		.disableClassFormatChanges()
		.ignore(ElementMatchers.nameStartsWith("dev.aspirezero.err.shaded.net.bytebuddy."))
		.type(ElementMatchers.hasSuperType(ElementMatchers.named("org.osgi.framework.Bundle")).and(ElementMatchers.not(ElementMatchers.isInterface())))
		.transform((builder, typeDescription, classLoader, module, protectionDomain) ->
			builder
			.visit(
					Advice.to(BundleGetResourceAdvice.class)
					.on(ElementMatchers.named("getResource"))
					)
			.visit(
					Advice.to(BundleGetEntryAdvice.class)
					.on(ElementMatchers.named("getEntry"))
					)
					)
		.installOn(inst);
	}

	
}
