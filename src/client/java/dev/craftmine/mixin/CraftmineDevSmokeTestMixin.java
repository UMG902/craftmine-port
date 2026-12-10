/*
 * Dev-only client smoke test harness.
 *
 * Armed ONLY by the system property -Dcraftmine.dev.smoke=true (loom passes it
 * to runClient when gradle is invoked with -PdevSmokeTest). In a production
 * install the property is never set and every tick does a single boolean check.
 *
 * When armed, the harness drives the client through the flow a player would
 * perform manually, and logs clearly tagged milestones:
 *
 *   1. title screen reached         -> "[dev-smoke] title screen reached"
 *   2. fresh world creation         -> createFreshLevel (normal world preset,
 *                                      creative, commands enabled) - the same
 *                                      call the vanilla demo flow makes
 *   3. joined the integrated server -> "[dev-smoke] joined world ..."
 *   4. clean exit                   -> "[dev-smoke] SMOKE TEST OK" + stop()
 *
 * A watchdog aborts with the blocking screen's class name if world creation
 * does not reach the join stage within ~2 minutes.
 */
package dev.craftmine.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class CraftmineDevSmokeTestMixin {
    private static final Logger DEV_SMOKE = LoggerFactory.getLogger("craftmine-dev-smoke");
    private static final boolean ARMED = Boolean.getBoolean("craftmine.dev.smoke");
    private static final String WORLD_NAME = "dev-smoke-test";
    private static final int TITLE_DELAY_TICKS = 120;   // ~6s at the title screen
    private static final int IN_WORLD_TICKS = 400;      // ~20s inside the world
    private static final int WATCHDOG_TICKS = 2400;     // ~2min creation watchdog

    private static int craftmine$titleTicks;
    private static int craftmine$inWorldTicks;
    private static int craftmine$watchdogTicks;
    private static int craftmine$onboardingTicks;
    private static int craftmine$cameraStage = -1;
    private static boolean craftmine$onboardingDismissed;
    private static boolean craftmine$createTriggered;
    private static boolean craftmine$joined;

    @Inject(method = "tick", at = @At("HEAD"))
    private void craftmine$devSmokeTestTick(CallbackInfo ci) {
        if (!ARMED) {
            return;
        }
        Minecraft mc = (Minecraft) (Object) this;

        if (mc.level != null) {
            if (!craftmine$joined) {
                craftmine$joined = true;
                DEV_SMOKE.info("joined world: dimension={} player={} server={}",
                    mc.level.dimension().identifier(),
                    mc.player == null ? "?" : mc.player.blockPosition(),
                    mc.getSingleplayerServer() != null ? "integrated" : "remote");
            }
            if (mc.player != null) {
                // Dev-only: drive the camera to positions where the hub's
                // window surfaces are actually IN FRAME:
                //   stage 0: spawn (13,2,8) yaw west  -> the west wall sky
                //            blocks + the memory-lane occlusion check
                //   stage 1: (8.5,2,7) yaw north      -> the north shimmering
                //            door at (8..9, 2..3, 0), 7 blocks ahead
                //   stage 2: (8.5,2,9) yaw south      -> the south shimmering
                //            door at (8..9, 2..3, 16), 7 blocks ahead
                //   stage 3: spawn yaw east           -> the east wall
                // Minecraft yaw: 0=south(+Z), 90=west(-X), 180=north(-Z),
                // 270=east(+X). absMoveTo every tick keeps the position put
                // (the movement-tick physics would otherwise walk/fall away).
                int stage = craftmine$inWorldTicks / 100;
                if (stage != craftmine$cameraStage) {
                    craftmine$cameraStage = stage;
                    DEV_SMOKE.info("camera stage {}", stage);
                }
                switch (stage) {
                    case 1 -> {
                        mc.player.setPos(8.5, 2.0, 7.0);
                        mc.player.setYRot(180.0f);
                        mc.player.setXRot(-8.0f);
                    }
                    case 2 -> {
                        mc.player.setPos(8.5, 2.0, 9.0);
                        mc.player.setYRot(0.0f);
                        mc.player.setXRot(-8.0f);
                    }
                    default -> {
                        mc.player.setYRot(stage == 3 ? 270.0f : 90.0f);
                        mc.player.setXRot(0.0f);
                    }
                }
                mc.player.setYHeadRot(mc.player.getYRot());
                mc.player.setYBodyRot(mc.player.getYRot());
            }
            if (++craftmine$inWorldTicks >= IN_WORLD_TICKS) {
                DEV_SMOKE.info("SMOKE TEST OK - title screen reached, world joined and {} camera stages covered",
                    craftmine$cameraStage + 1);
                try {
                    mc.disconnectFromWorld(Component.empty());
                } catch (Exception e) {
                    DEV_SMOKE.warn("disconnect threw, stopping anyway", e);
                }
                mc.stop();
            }
            return;
        }

        if (craftmine$createTriggered) {
            // creation flow is running (resource reload / level loading screens)
            if (++craftmine$watchdogTicks >= WATCHDOG_TICKS) {
                DEV_SMOKE.error("SMOKE TEST FAILED - world creation did not join within watchdog; stuck screen={}",
                    mc.gui.screen() == null ? "null" : mc.gui.screen().getClass().getName());
                mc.stop();
            }
            return;
        }

        if (mc.gui.screen() instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen onboarding) {
            // first-run onboarding screen covers the title screen; the
            // "Continue" button calls onClose(), so do exactly that once
            if (!craftmine$onboardingDismissed && ++craftmine$onboardingTicks >= 40) {
                craftmine$onboardingDismissed = true;
                DEV_SMOKE.info("dismissing accessibility onboarding screen (Continue)");
                onboarding.onClose();
            }
            return;
        }

        if (mc.gui.screen() instanceof TitleScreen) {
            if (++craftmine$titleTicks == 1) {
                DEV_SMOKE.info("title screen reached");
            }
            if (craftmine$titleTicks >= TITLE_DELAY_TICKS) {
                craftmine$createTriggered = true;
                DEV_SMOKE.info("creating fresh world '{}' (normal preset, creative)", WORLD_NAME);
                mc.createWorldOpenFlows().createFreshLevel(
                    WORLD_NAME,
                    new LevelSettings(WORLD_NAME, GameType.CREATIVE,
                        LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(12345L, true, false),
                    WorldPresets::createNormalWorldDimensions,
                    null);
            }
        } else {
            // not at title yet (early loading screen) - wait patiently
            if (craftmine$titleTicks > 0) {
                DEV_SMOKE.info("title left before join, screen={} - waiting",
                    mc.gui.screen() == null ? "null" : mc.gui.screen().getClass().getSimpleName());
            }
        }
    }
}
