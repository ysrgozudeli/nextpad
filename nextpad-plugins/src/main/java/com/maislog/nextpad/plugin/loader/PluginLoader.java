package com.maislog.nextpad.plugin.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.maislog.nextpad.plugin.api.NextPadPlugin;
import com.maislog.nextpad.plugin.api.PluginMetadata;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;

/**
 * Loads plugins from the plugin directory.
 */
public class PluginLoader {
    private static final String PLUGIN_DIR = System.getProperty("user.home") + "/.nextpad/plugins";
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final List<NextPadPlugin> loadedPlugins = new ArrayList<>();

    /**
     * Loads all plugins from the plugin directory.
     */
    public List<NextPadPlugin> loadPlugins() {
        Path pluginPath = Paths.get(PLUGIN_DIR);

        if (!Files.exists(pluginPath)) {
            try {
                Files.createDirectories(pluginPath);
            } catch (IOException e) {
                System.err.println("Failed to create plugin directory: " + e.getMessage());
                return loadedPlugins;
            }
        }

        try {
            Files.list(pluginPath)
                    .filter(path -> path.toString().endsWith(".jar"))
                    .forEach(this::loadPlugin);
        } catch (IOException e) {
            System.err.println("Failed to list plugins: " + e.getMessage());
        }

        return loadedPlugins;
    }

    private void loadPlugin(Path jarPath) {
        try (JarFile jarFile = new JarFile(jarPath.toFile())) {
            // Read plugin.json from the JAR
            var entry = jarFile.getEntry("plugin.json");
            if (entry == null) {
                System.err.println("No plugin.json found in: " + jarPath);
                return;
            }

            PluginDescriptor descriptor = objectMapper.readValue(
                    jarFile.getInputStream(entry),
                    PluginDescriptor.class
            );

            // Load the plugin class
            URLClassLoader classLoader = new URLClassLoader(
                    new URL[]{jarPath.toUri().toURL()},
                    this.getClass().getClassLoader()
            );

            Class<?> pluginClass = classLoader.loadClass(descriptor.getEntrypoint());
            NextPadPlugin plugin = (NextPadPlugin) pluginClass.getDeclaredConstructor().newInstance();

            loadedPlugins.add(plugin);
            System.out.println("Loaded plugin: " + descriptor.getName() + " v" + descriptor.getVersion());

        } catch (Exception e) {
            System.err.println("Failed to load plugin from " + jarPath + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    public List<NextPadPlugin> getLoadedPlugins() {
        return new ArrayList<>(loadedPlugins);
    }

    /**
     * Internal descriptor class for plugin.json parsing.
     */
    private static class PluginDescriptor {
        private String id;
        private String name;
        private String version;
        private String entrypoint;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public String getEntrypoint() {
            return entrypoint;
        }

        public void setEntrypoint(String entrypoint) {
            this.entrypoint = entrypoint;
        }
    }
}
