package dev.craftmine;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.io.Reader;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Craftmine config file: {@code config/craftmine.properties} (the instance's
 * config folder).
 *
 * <p>Options, in the order the file is written:
 * <ul>
 *   <li>{@code unoriginal_features} (default {@code false}) - master switch for every feature that
 *   was NOT in the original 25w14craftmine snapshot. When {@code false} none of them exist: the
 *   QoL unlock tab is hidden, the extra unlocks are hidden, reroll/relock cannot be used, the
 *   unoriginal boss mines never roll. Every future non-original feature must be gated behind
 *   {@link #unoriginalFeatures()}.</li>
 *   <li>Per-feature sub-toggles, all default {@code true}, each controlling exactly one unoriginal
 *   feature. They only have an effect while the master switch is on - a sub-toggle can never
 *   switch a feature on by itself:
 *     <ul>
 *       <li>{@code unoriginal_relock_tree} - the relock feature (ctrl+click an unlock to take it back);</li>
 *       <li>{@code unoriginal_reroll_tree} - the reroll button in the minecrafter;</li>
 *       <li>{@code unoriginal_extra_unlocks} - the extra unlocks added to the normal unlock tabs;</li>
 *       <li>{@code unoriginal_guardian_boss} - the elder guardian boss mine (\"The Elder One\");</li>
 *       <li>{@code unoriginal_breeze_boss} - the breeze boss mine (\"The Breezy One\").</li>
 *     </ul></li>
 * </ul>
 *
 * <p>The file is read on startup and written whenever it is missing keys or a value is changed
 * (in game through Mod Menu's config button, when Mod Menu is installed). Changes take effect
 * after a restart: the unlock tree is built once per session.
 */
public final class CraftmineConfig {
    private static final String KEY_UNORIGINAL = "unoriginal_features";
    private static final String KEY_RELOCK_TREE = "unoriginal_relock_tree";
    private static final String KEY_REROLL_TREE = "unoriginal_reroll_tree";
    private static final String KEY_EXTRA_UNLOCKS = "unoriginal_extra_unlocks";
    private static final String KEY_GUARDIAN_BOSS = "unoriginal_guardian_boss";
    private static final String KEY_BREEZE_BOSS = "unoriginal_breeze_boss";

    /**
     * Every switch in file order: the master first, the bosses last. The config screen
     * shows them in this order too.
     */
    public static final List<String> SWITCH_KEYS = List.of(
        KEY_UNORIGINAL, KEY_RELOCK_TREE, KEY_REROLL_TREE, KEY_EXTRA_UNLOCKS, KEY_GUARDIAN_BOSS, KEY_BREEZE_BOSS);

    /** Sub-feature scope for unoriginal unlock nodes: the relock branch of the QoL tab. */
    public static final String FEATURE_RELOCK_TREE = "relock_tree";
    /** Sub-feature scope for unoriginal unlock nodes: the reroll branch of the QoL tab. */
    public static final String FEATURE_REROLL_TREE = "reroll_tree";
    /** Sub-feature scope for unoriginal unlock nodes: extra unlocks on the normal tabs. */
    public static final String FEATURE_EXTRA_UNLOCKS = "extra_unlocks";

    private static volatile boolean loaded;
    private static volatile boolean unoriginalFeatures;
    private static volatile boolean guardianBoss = true;
    private static volatile boolean breezeBoss = true;
    private static volatile boolean relockTree = true;
    private static volatile boolean rerollTree = true;
    private static volatile boolean extraUnlocks = true;

    private CraftmineConfig() {
    }

    /** Loads the config now (called from the mod initializer) so the file is created and logged at startup. */
    public static void init() {
        ensureLoaded();
    }

    private static void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    /** True when the "unoriginal features" master switch is on. Off by default. */
    public static boolean unoriginalFeatures() {
        ensureLoaded();
        return unoriginalFeatures;
    }

    /** Master switch AND the guardian-boss sub-toggle. */
    public static boolean guardianBoss() {
        ensureLoaded();
        return unoriginalFeatures && guardianBoss;
    }

    /** Master switch AND the breeze-boss sub-toggle. */
    public static boolean breezeBoss() {
        ensureLoaded();
        return unoriginalFeatures && breezeBoss;
    }

    /** Master switch AND the relock sub-toggle. */
    public static boolean relockTree() {
        ensureLoaded();
        return unoriginalFeatures && relockTree;
    }

    /** Master switch AND the reroll sub-toggle. */
    public static boolean rerollTree() {
        ensureLoaded();
        return unoriginalFeatures && rerollTree;
    }

    /** Master switch AND the extra-unlocks sub-toggle. */
    public static boolean extraUnlocks() {
        ensureLoaded();
        return unoriginalFeatures && extraUnlocks;
    }

    /**
     * The stored value of one switch, without the master gating (what the config screen shows).
     * {@code key} must be one of {@link #SWITCH_KEYS}.
     */
    public static boolean switchValue(String key) {
        ensureLoaded();
        return switch (key) {
            case KEY_UNORIGINAL -> unoriginalFeatures;
            case KEY_RELOCK_TREE -> relockTree;
            case KEY_REROLL_TREE -> rerollTree;
            case KEY_EXTRA_UNLOCKS -> extraUnlocks;
            case KEY_GUARDIAN_BOSS -> guardianBoss;
            case KEY_BREEZE_BOSS -> breezeBoss;
            default -> throw new IllegalArgumentException("not a Craftmine switch: " + key);
        };
    }

    /** Sets one switch and writes the file (in file order). Takes effect after a restart. */
    public static synchronized void setSwitch(String key, boolean value) {
        ensureLoaded();
        switch (key) {
            case KEY_UNORIGINAL -> unoriginalFeatures = value;
            case KEY_RELOCK_TREE -> relockTree = value;
            case KEY_REROLL_TREE -> rerollTree = value;
            case KEY_EXTRA_UNLOCKS -> extraUnlocks = value;
            case KEY_GUARDIAN_BOSS -> guardianBoss = value;
            case KEY_BREEZE_BOSS -> breezeBoss = value;
            default -> throw new IllegalArgumentException("not a Craftmine switch: " + key);
        }
        save();
    }

    /**
     * Query-time gate for unoriginal unlock nodes: {@code feature} is {@code null} for
     * master-only nodes, otherwise the named sub-toggle must also be on (and the master
     * switch, as always). Fail-closed: an unknown feature string keeps the node off -
     * new scopes must be added here (and as a config key) explicitly.
     */
    public static boolean unoriginalFeatureAllowed(String feature) {
        if (!unoriginalFeatures()) {
            return false;
        }
        if (feature == null) {
            return true;
        }
        return switch (feature) {
            case FEATURE_RELOCK_TREE -> relockTree;
            case FEATURE_REROLL_TREE -> rerollTree;
            case FEATURE_EXTRA_UNLOCKS -> extraUnlocks;
            case "guardian_boss" -> guardianBoss;
            case "breeze_boss" -> breezeBoss;
            default -> false;
        };
    }

    /** The file this mod reads (the instance config folder, craftmine.properties). */
    public static Path configPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("craftmine.properties");
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }
        Path path = configPath();
        Properties properties = new Properties();
        boolean rewrite = true;
        if (Files.isRegularFile(path)) {
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                properties.load(reader);
                rewrite = !properties.containsKey(KEY_UNORIGINAL) || !properties.containsKey(KEY_GUARDIAN_BOSS)
                    || !properties.containsKey(KEY_BREEZE_BOSS) || !properties.containsKey(KEY_RELOCK_TREE)
                    || !properties.containsKey(KEY_REROLL_TREE) || !properties.containsKey(KEY_EXTRA_UNLOCKS);
            } catch (IOException | IllegalArgumentException e) {
                Craftmine.LOGGER.error("Craftmine: could not read {}, using defaults", path, e);
            }
        }
        unoriginalFeatures = parseSwitch(properties, KEY_UNORIGINAL, false);
        guardianBoss = parseFeature(properties, KEY_GUARDIAN_BOSS);
        breezeBoss = parseFeature(properties, KEY_BREEZE_BOSS);
        relockTree = parseFeature(properties, KEY_RELOCK_TREE);
        rerollTree = parseFeature(properties, KEY_REROLL_TREE);
        extraUnlocks = parseFeature(properties, KEY_EXTRA_UNLOCKS);
        loaded = true;
        if (rewrite) {
            save();
        }
        Craftmine.LOGGER.info("Craftmine: config file {}", path.toAbsolutePath());
        Craftmine.LOGGER.info("Craftmine: unoriginal_features = {} (relock_tree {}, reroll_tree {}, extra_unlocks {}, guardian_boss {}, breeze_boss {})",
            unoriginalFeatures, relockTree, rerollTree, extraUnlocks, guardianBoss, breezeBoss);
    }

    /**
     * Writes the whole file in {@link #SWITCH_KEYS} order (master first, bosses last),
     * with the explanatory header. Called after any change and when keys were missing.
     */
    private static void save() {
        Path path = configPath();
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                writer.write("# Craftmine config\n");
                writer.write("# unoriginal_features: master switch for every feature that was not in the original\n");
                writer.write("# 25w14craftmine snapshot (QoL unlock tab, reroll, relock, extra unlocks, boss mines).\n");
                writer.write("# false = off (default), true = the per-feature switches below take effect.\n");
                writer.write("# unoriginal_<feature>: per-feature switch, default true. Each controls exactly one\n");
                writer.write("# feature and only has an effect while the master switch is on.\n");
                writer.write("# Changes take effect after a restart.\n");
                for (String key : SWITCH_KEYS) {
                    writer.write(key + "=" + switchValueUnchecked(key) + "\n");
                }
            }
        } catch (IOException e) {
            Craftmine.LOGGER.error("Craftmine: could not write {}", path, e);
        }
    }

    /** Current stored value, for the writer (the switches are already loaded at this point). */
    private static boolean switchValueUnchecked(String key) {
        return switch (key) {
            case KEY_UNORIGINAL -> unoriginalFeatures;
            case KEY_RELOCK_TREE -> relockTree;
            case KEY_REROLL_TREE -> rerollTree;
            case KEY_EXTRA_UNLOCKS -> extraUnlocks;
            case KEY_GUARDIAN_BOSS -> guardianBoss;
            case KEY_BREEZE_BOSS -> breezeBoss;
            default -> throw new IllegalArgumentException("not a Craftmine switch: " + key);
        };
    }

    private static boolean parseFeature(Properties properties, String key) {
        return parseSwitch(properties, key, true);
    }

    /**
     * Reads a true/false switch. Anything else (a typo such as "ture") is not
     * silently read as false: it logs a warning naming the key and the value
     * and uses the default. Case and surrounding spaces are ignored.
     */
    private static boolean parseSwitch(Properties properties, String key, boolean defaultValue) {
        String raw = properties.getProperty(key);
        if (raw == null) {
            return defaultValue;
        }
        String value = raw.trim();
        if (value.equalsIgnoreCase("true")) {
            return true;
        }
        if (value.equalsIgnoreCase("false")) {
            return false;
        }
        Craftmine.LOGGER.warn("Craftmine: config key '{}' has value '{}', which is not true or false; using {} instead. Fix the value in {}",
            key, raw, defaultValue, configPath());
        return defaultValue;
    }
}
