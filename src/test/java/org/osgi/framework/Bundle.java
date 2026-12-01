package org.osgi.framework;

import java.net.URL;

public interface Bundle {
	String getSymbolicName();
	URL getEntry(String path);
}
