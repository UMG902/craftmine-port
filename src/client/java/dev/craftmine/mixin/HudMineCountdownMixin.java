/*
 * The hub's "Entering Mine in: N seconds" countdown, drawn the way the
 * 25w14craftmine snapshot draws it.
 *
 * The server sends the countdown as an action-bar message every second
 * (ServerLevelMixin.craftmine$handleMineCountdown, key "mine.enter", whole
 * seconds as the argument). The snapshot styles that message with a float
 * scale f2 = 0.75 + 6 * f^2, where f = 1 - seconds / 10 (its countdown is
 * 200 ticks and the message is sent every 20 ticks, so f is exact per message),
 * and its text renderer then:
 *   - draws the text scaled by f2 about the action-bar anchor;
 *   - when f2 > 1, offsets it by two sine terms, amplitude (0.4 * f2)^2 and
 *     periods 3000 / (f2^2 * 0.4) and 1500 / (f2^2 * 0.4) ms, truncated to
 *     whole pixels. The offset is zero until the amplitude reaches a pixel,
 *     which is why the shake starts at about 4 seconds.
 * The snapshot's style system does not exist in 26.3, so the same numbers are
 * applied here to the vanilla action bar (Hud.extractOverlayMessage). Only the
 * countdown key is changed; "mine.leave" and every other overlay message keep
 * vanilla rendering. The sound was already matched in ServerLevelMixin.
 *
 * Vanilla extractOverlayMessage is copied for position, fade and colour.
 */
package dev.craftmine.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class HudMineCountdownMixin {

    private static final String ENTER_KEY = "mine.enter";
    private static final float TWO_PI = 6.2831855f;

    @Shadow
    private Component overlayMessageString;

    @Shadow
    private int overlayMessageTime;

    @Shadow
    private boolean animateOverlayMessageColor;

    @Shadow
    public abstract Font getFont();

    // 26.4: extractOverlayMessage lost its DeltaTracker parameter - the tracker
    // now travels on GuiGraphicsExtractor (graphics.deltaTracker()).
    @Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void craftmine$extractMineEnterCountdown(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        Integer seconds = craftmine$enterCountdownSeconds(this.overlayMessageString);
        if (seconds == null || this.overlayMessageTime <= 0) {
            return; // not the countdown: vanilla overlay rendering
        }
        ci.cancel();

        float partialTick = graphics.deltaTracker().getGameTimeDeltaPartialTick(false);
        float remaining = (float) this.overlayMessageTime - partialTick;
        int alpha = (int) (remaining * 255.0f / 20.0f);
        if (alpha > 255) {
            alpha = 255;
        }
        if (alpha <= 0) {
            return;
        }

        float scale = craftmine$countdownScale(seconds);
        int offsetX = 0;
        int offsetY = 0;
        if (scale > 1.0f) {
            long millis = Util.getMillis();
            float amplitude = scale * 0.4f;
            float denominator = scale * scale * 0.4f;
            float period1 = 3000.0f / denominator;
            float period2 = 1500.0f / denominator;
            float shake = amplitude * amplitude;
            offsetX = (int) (Math.sin((float) millis % period1 / period1 * TWO_PI) * shake);
            offsetY = (int) (Math.sin((float) millis % period2 / period2 * TWO_PI) * shake);
        }

        int color;
        if (this.animateOverlayMessageColor) {
            color = Mth.hsvToArgb(remaining / 50.0f, 0.7f, 0.6f, alpha);
        } else {
            color = ARGB.white(alpha);
        }

        Font font = this.getFont();
        int width = font.width(this.overlayMessageString);

        graphics.nextStratum();
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) (graphics.guiWidth() / 2), (float) (graphics.guiHeight() - 68));
        graphics.pose().scale(scale, scale);
        graphics.textWithBackdrop(font, this.overlayMessageString, -width / 2 + offsetX, -4 + offsetY, width, color);
        graphics.pose().popMatrix();
    }

    /**
     * f = 1 - seconds / 10 because the countdown is 200 ticks and the message
     * carries whole seconds; f2 = 0.75 + 6 f^2 as in the snapshot.
     */
    private static float craftmine$countdownScale(int seconds) {
        float f = 1.0f - seconds / 10.0f;
        return 0.75f + 6.0f * f * f;
    }

    /** Seconds from a "mine.enter" message, or null for any other overlay message. */
    private static Integer craftmine$enterCountdownSeconds(Component message) {
        if (message == null) {
            return null;
        }
        ComponentContents contents = message.getContents();
        if (!(contents instanceof TranslatableContents translatable) || !ENTER_KEY.equals(translatable.getKey())) {
            return null;
        }
        Object[] args = translatable.getArgs();
        if (args.length == 0) {
            return null;
        }
        Object first = args[0];
        if (first instanceof Number number) {
            return number.intValue();
        }
        String text = first instanceof Component component ? component.getString() : String.valueOf(first);
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
