# Eclipse Resource Redirector

Eclipse Resource Redirector allows the replacement of resources provided by Eclipse plug-ins without modifying the original installation. It uses a Java instrumentation agent to transparently redirect OSGi bundle resource lookups to replacement files on disk.

The project was originally created to make it possible to use [Eclipse-Dual-Tone](https://github.com/eclipse-platform/ui-best-practices/tree/main/iconpacks/eclipse-dual-tone) icons as replacements for the icons shipped with Eclipse without modifying the installation.

## Requirements

- Java 21 or later for the JVM running Eclipse.
- Maven to build the agent.
- A readable JSON mapping file and a readable directory containing your replacement files.

## Build

From the project directory, build the shaded agent JAR:

```shell
mvn clean package
```

The resulting agent JAR is `target/eclipse-resource-redirector-<version>.jar`. The JAR includes its runtime dependencies; Byte Buddy and Gson-related packages are relocated to reduce conflicts with Eclipse and other agents.

Run the test suite with:

```shell
mvn test
```

## Create a mapping file

The mapping file uses a JSON object format based on eclipse-dual-tone's [icon-mapping.json](https://github.com/eclipse-platform/ui-best-practices/blob/main/iconpacks/eclipse-dual-tone/icon-mapping.json). Each property is a replacement file path relative to the replacement directory (`mappedResources`). Its value is an array of bundle resources to replace. Write each source as `<bundle-symbolic-name>/<resource-path>`:

```json
{
  "icons/redirected.svg": [
    "org.eclipse.ui/icons/full/obj16/sample.svg",
    "org.eclipse.jface/icons/full/sample.svg"
  ]
}
```

With `mappedResources` set to `D:/resource-replacements`, both source resources resolve to the replacement file `D:/resource-replacements/icons/redirected.svg`. One replacement can therefore serve multiple bundle resources. If multiple JSON entries map the same bundle resource, the later entry takes precedence.

The resource path may have a leading slash; leading slashes are ignored. Bundle symbolic names must match the name reported by the bundle.

## Configure Eclipse

Add the agent argument after `-vmargs` in the Eclipse installation's `eclipse.ini`

```text
-vmargs
-javaagent:D:/tools/eclipse-resource-redirector-<version>.jar=mappingFile=D:/resource-replacements/mapping.json,mappedResources=D:/resource-replacements
```

The argument format is:

```text
-javaagent:<agent-jar>=mappingFile=<mapping-json>,mappedResources=<replacement-directory>
```

`mappingFile` and `mappedResources` are required. Relative paths are resolved against the JVM's working directory. Commas delimit options, so do not use commas in either path. Duplicate or unknown options are rejected.

## What the agent changes

- Instruments concrete implementations of `org.osgi.framework.Bundle` and checks calls to `getEntry(String)` and `getResource(String)`.
- Returns a file: URL pointing to the replacement file when a mapping matches and the replacement is valid.
- Leaves the bundle's normal lookup unchanged when there is no mapping or when the replacement is missing, unreadable, or not a regular file.
- Logs startup and successful redirects using `java.util.logging`.

## Path handling

- Replacement paths in the JSON file must be relative and must not escape the configured replacement directory.
- The agent resolves paths at lookup time and ignores replacements whose resolved file is outside that directory, including paths that escape through symbolic links.
- Keep the mapping and replacement files under your control; they determine which files are exposed as bundle resources.
- The mapping file must be a readable regular file, and the replacement directory must be a readable directory. Invalid or inaccessible startup configuration prevents the agent from initializing.

## Troubleshooting

### Some icons are not replaced

Eclipse may retain previously loaded UI resources and persisted state.
If some icons are not replaced after configuring the agent or changing
the mappings, start Eclipse **once** with the following command-line arguments:

```text
-clean -clearPersistedState
```

## License

This project is licensed under the Apache License 2.0.
See [LICENSE](LICENSE) for details.

Third-party components included in the distribution are subject
to their respective licenses and attribution requirements.
See [NOTICE](NOTICE) for details.