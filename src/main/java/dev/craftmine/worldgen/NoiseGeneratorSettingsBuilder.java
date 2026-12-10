/*
 * Ported from 25w14craftmine (NoiseGeneratorSettings.Builder + salt field).
 * Adapted to the 26.4 NoiseGeneratorSettings record component set. The former
 * defaultBlock component is represented by replacing the old base-stone leaves
 * in the material-rule tree.
 */
package dev.craftmine.worldgen;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.ConditionRule;
import net.minecraft.world.level.levelgen.material.rule.OreVeinRule;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.SpawnTargetPoint;
import net.minecraft.world.level.levelgen.Aquifer;

public class NoiseGeneratorSettingsBuilder {
    private NoiseSettings noiseSettings;
    private BlockState defaultBlock;
    private BlockState defaultFluid;
    private NoiseRouter noiseRouter;
    private Holder<MaterialRule> materialRule;
    private List<SpawnTargetPoint> spawnTarget;
    private int seaLevel;
    private boolean disableMobGeneration;
    private Optional<Aquifer.Config> aquifers;
    private boolean useLegacyRandomSource;
    private NoiseGeneratorSettings.DebugFunctions debugFunctions = NoiseGeneratorSettings.DebugFunctions.EMPTY;
    private long salt;

    public NoiseGeneratorSettingsBuilder(NoiseGeneratorSettings settings) {
        this.noiseSettings = settings.noiseSettings();
        // 26.4 removed the explicit defaultBlock record component. All base
        // presets used by CraftMine (overworld, caves, amplified, floating
        // islands) used stone as their default underground material in 26.3.
        this.defaultBlock = Blocks.STONE.defaultBlockState();
        this.defaultFluid = settings.defaultFluid();
        this.noiseRouter = settings.noiseRouter();
        this.materialRule = settings.materialRule();
        this.spawnTarget = settings.spawnTarget();
        this.seaLevel = settings.seaLevel();
        this.disableMobGeneration = settings.disableMobGeneration();
        this.aquifers = settings.aquifers();
        this.useLegacyRandomSource = settings.useLegacyRandomSource();
        this.debugFunctions = settings.debugFunctions();
    }

    public NoiseGeneratorSettingsBuilder noiseSettings(NoiseSettings noiseSettings) {
        this.noiseSettings = noiseSettings;
        return this;
    }

    public NoiseGeneratorSettingsBuilder defaultBlock(BlockState blockState) {
        this.defaultBlock = blockState;
        return this;
    }

    /** The 26.3 default block, retained as a builder value for generators that need it. */
    public BlockState defaultBlock() {
        return this.defaultBlock;
    }

    public NoiseGeneratorSettingsBuilder defaultFluid(BlockState blockState) {
        this.defaultFluid = blockState;
        return this;
    }

    public NoiseGeneratorSettingsBuilder noiseRouter(NoiseRouter noiseRouter) {
        this.noiseRouter = noiseRouter;
        return this;
    }

    /** Current router value - lets effect configurers rebuild it from the base settings. */
    public NoiseRouter noiseRouter() {
        return this.noiseRouter;
    }

    public NoiseGeneratorSettingsBuilder surfaceRule(Holder<MaterialRule> materialRule) {
        this.materialRule = materialRule;
        return this;
    }

    public NoiseGeneratorSettingsBuilder modifySurfaceRule(UnaryOperator<MaterialRule> unaryOperator) {
        this.materialRule = Holder.direct(unaryOperator.apply(this.materialRule.value()));
        return this;
    }

    public NoiseGeneratorSettingsBuilder spawnTarget(List<SpawnTargetPoint> list) {
        this.spawnTarget = list;
        return this;
    }

    public NoiseGeneratorSettingsBuilder seaLevel(int n) {
        this.seaLevel = n;
        return this;
    }

    public int seaLevel() {
        return this.seaLevel;
    }

    public NoiseGeneratorSettingsBuilder disableMobGeneration(boolean bl) {
        this.disableMobGeneration = bl;
        return this;
    }

    public NoiseGeneratorSettingsBuilder aquifersEnabled(boolean bl) {
        // 26.3 aquifer configs are embedded in the noise router construction;
        // kept for API parity (no-op).
        return this;
    }

    public NoiseGeneratorSettingsBuilder oreVeinsEnabled(boolean bl) {
        // 26.3 folded ore veins into the material rules; kept for API parity (no-op).
        return this;
    }

    public NoiseGeneratorSettingsBuilder useLegacyRandomSource(boolean bl) {
        this.useLegacyRandomSource = bl;
        return this;
    }

    public NoiseGeneratorSettingsBuilder salt(long l) {
        this.salt = l;
        return this;
    }

    public long salt() {
        return this.salt;
    }

    public NoiseGeneratorSettings create() {
        MaterialRule rule = replaceBaseStone(this.materialRule.value(), Blocks.STONE.defaultBlockState(), this.defaultBlock);
        return new NoiseGeneratorSettings(this.noiseSettings, this.defaultFluid,
            this.noiseRouter, Holder.direct(rule), this.spawnTarget, this.seaLevel,
            this.disableMobGeneration, this.aquifers, this.useLegacyRandomSource, this.debugFunctions);
    }

    /**
     * In 26.3 the terrain pipeline received defaultBlock separately. In
     * 26.4 that choice is expressed by the material-rule tree instead. Replace
     * only base-stone outputs, leaving biome surfaces, ores and other materials
     * intact. These rule records are the public 26.4 material-rule shapes.
     */
    private static MaterialRule replaceBaseStone(MaterialRule rule, BlockState from, BlockState to) {
        if (from.equals(to)) {
            return rule;
        }
        if (rule instanceof MaterialRule.HolderHolder holderHolder) {
            MaterialRule inner = holderHolder.holder().value();
            MaterialRule mapped = replaceBaseStone(inner, from, to);
            return mapped == inner ? rule : new MaterialRule.HolderHolder(Holder.direct(mapped));
        }
        if (rule instanceof SequenceRule sequenceRule) {
            List<MaterialRule> mapped = sequenceRule.sequence().stream()
                .map(child -> replaceBaseStone(child, from, to)).toList();
            return mapped.equals(sequenceRule.sequence()) ? rule : new SequenceRule(mapped);
        }
        if (rule instanceof ConditionRule conditionRule) {
            MaterialRule mapped = replaceBaseStone(conditionRule.thenRun(), from, to);
            return mapped == conditionRule.thenRun() ? rule : new ConditionRule(conditionRule.ifTrue(), mapped);
        }
        if (rule instanceof BlockRule blockRule && from.equals(blockRule.resultState())) {
            return new BlockRule(to);
        }
        if (rule instanceof OreVeinRule oreVeinRule && from.equals(oreVeinRule.fillerBlock())) {
            return new OreVeinRule(oreVeinRule.oreBlock(), oreVeinRule.rawOreBlock(), to,
                oreVeinRule.rawOreChance(), oreVeinRule.density(), oreVeinRule.richness(), oreVeinRule.fillerGap());
        }
        return rule;
    }
}
