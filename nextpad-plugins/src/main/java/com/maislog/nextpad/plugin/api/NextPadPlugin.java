package com.maislog.nextpad.plugin.api;

/**
 * Base interface that all NextPad plugins must implement.
 */
public interface NextPadPlugin {
    /**
     * Called when the plugin is loaded.
     *
     * @param context The editor context providing access to the application
     */
    void onLoad(EditorContext context);

    /**
     * Called when the plugin is unloaded.
     */
    void onUnload();

    /**
     * Gets the plugin metadata.
     */
    PluginMetadata getMetadata();
}
