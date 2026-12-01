package dev.aspirezero.err.advice;

import java.net.URL;
import java.util.logging.Logger;

import dev.aspirezero.err.model.BundleSymbolicNameResolver;
import dev.aspirezero.err.model.MappingRegistry;
import net.bytebuddy.asm.Advice;

public class BundleGetResourceAdvice {
	public static final Logger LOGGER = Logger.getLogger(BundleGetResourceAdvice.class.getName());
	
	@Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
	static URL onEnter(@Advice.This Object bundle, @Advice.Argument(0) String original) {
		if (original == null) {
			return null;
		}
		
		String bundleName = BundleSymbolicNameResolver.getSymbolicName(bundle);
		if (bundleName == null) {
			return null;
		}
		
		URL replacement = MappingRegistry.getMappedResource(bundleName, original);
		if (replacement != null) {
			LOGGER.info("Redirecting bundle resource " + bundleName + "/" + original + " to " + replacement);
			return replacement;
		}
		return null;
	}
	
	@Advice.OnMethodExit
	static void onExit(@Advice.Enter URL mappedResource, @Advice.Return(readOnly = false) URL result) {
		if (mappedResource != null) {
			result = mappedResource;
		}
	}
}
