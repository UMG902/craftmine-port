/*
 * Extra jumps (unlocks jump_king, mega_jump, jump_king_N) ported from the snapshot.
 * The jump block remains vanilla's LivingEntity.aiStep block (jumpFromGround, then
 * noJumpDelay = 10), with only its ground check widened for unlocked air jumps.
 *
 * The vanilla held-key gate and cooldown are deliberately left intact: holding jump
 * repeats when the 10-tick cooldown expires, while releasing resets the cooldown so
 * separate presses can trigger without an artificial rate limit.
 *
 * Snapshot rules: H() allows an extra jump while MAX_JUMPS is not 1 and is greater
 * than the jumps started off the ground since landing, plus 1. The attribute is the
 * total number of jumps before landing (1 = vanilla). The vanilla jump impulse,
 * including its sprint push, is unchanged; off-ground jumps increment the counter.
 * The counter resets when the player is on the ground.
 *
 * Water and lava retain vanilla behavior. The client runs the same code as the server,
 * so no packet is needed.
 */
package dev.craftmine.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.craftmine.registry.CraftmineAttributes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class PlayerAirJumpMixin {

    @Shadow
    protected abstract float getJumpPower();

    /** Snapshot bv: jumps started off the ground since the last time the player was on the ground. */
    @Unique
    private int craftmine$jumpsSinceLanding;

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void craftmine$resetAirJumpCount(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof Player && self.onGround()) {
            this.craftmine$jumpsSinceLanding = 0;
        }
    }

    /** Snapshot x() counts a jump that starts off the ground. Vanilla jumpFromGround does the impulse and the sprint push. */
    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void craftmine$countAirJump(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self instanceof Player && this.getJumpPower() > 1.0E-5F && !self.onGround()) {
            this.craftmine$jumpsSinceLanding++;
        }
    }

    /**
     * Vanilla jump block: "if onGround, jump". The snapshot widens it to
     * "if onGround or H()". In 26.4 the fluid-threshold check was removed from this method, making
     * the jump-gating onGround() call ordinal 1.
     */
    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/LivingEntity;onGround()Z", ordinal = 1))
    private boolean craftmine$airJumpAllowed(boolean original) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (original || !(self instanceof Player)) {
            return original;
        }
        return this.craftmine$canAirJump(self);
    }

    /** Snapshot H(). */
    @Unique
    private boolean craftmine$canAirJump(LivingEntity self) {
        AttributeInstance maxJumps = self.getAttribute(CraftmineAttributes.MAX_JUMPS);
        if (maxJumps == null) {
            return false;
        }
        double value = maxJumps.getValue();
        return value != 1.0 && value > this.craftmine$jumpsSinceLanding + 1;
    }
}
