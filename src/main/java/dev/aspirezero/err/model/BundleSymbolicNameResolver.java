package dev.aspirezero.err.model;

import java.lang.reflect.Method;
import java.util.Optional;

/** Resolves OSGi bundle names while caching reflective lookup per implementation class */
public final class BundleSymbolicNameResolver {
	private static final ClassValue<Optional<Method>> ACCESSORS = new AccessorCache();

	public static final class AccessorCache extends ClassValue<Optional<Method>> {
		@Override
		protected Optional<Method> computeValue(Class<?> implementationType) {
			try {
				ClassLoader classLoader = implementationType.getClassLoader();
				Class<?> bundleType = Class.forName("org.osgi.framework.Bundle", false, classLoader);
				if (!bundleType.isAssignableFrom(implementationType)) {
					return Optional.empty();
				}

				Method getSymbolicName = bundleType.getMethod("getSymbolicName");
				if (getSymbolicName.getReturnType() != String.class) {
					return Optional.empty();
				}
				return Optional.of(getSymbolicName);
			} catch (ReflectiveOperationException | SecurityException | LinkageError e) {
				return Optional.empty();
			}
		}
	}

	private BundleSymbolicNameResolver() {}

	public static String getSymbolicName(Object bundle) {
		if (bundle == null) {
			return null;
		}

		Optional<Method> accessor = ACCESSORS.get(bundle.getClass());
		if (accessor.isEmpty()) {
			return null;
		}
		try {
			return (String) accessor.get().invoke(bundle);
		} catch (ReflectiveOperationException | SecurityException e) {
			return null;
		}
	}
}
