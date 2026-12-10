package dev.craftmine.mixin;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import dev.craftmine.command.LevelCommand;
import dev.craftmine.command.RoomCommand;
import dev.craftmine.command.UnlockCommand;
import dev.craftmine.command.UnlockWorldEffectCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the fork's own commands (craftmine registers Level/Unlock/Room/
 * UnlockWorldEffect in its vanilla Commands copy — the port overlays are
 * decompiled classes with no registration site, so the commands were dead).
 *
 * <p>26.4 redesign: Commands no longer keeps a {@code dispatcher} field and
 * its constructor takes only a {@code Consumer<CommandDispatcher>}. Vanilla
 * registers everything in the static
 * {@link Commands#registerVanillaCommands(CommandDispatcher, Commands.CommandSelection, CommandBuildContext)},
 * which {@code createVanilla}'s consumer lambda calls while the constructor
 * builds the full tree. Hooking its TAIL registers the fork's commands at the
 * same point the 26.3 hook did (after vanilla, before the parse/suggestion
 * boxes snapshot the tree).</p>
 */
@Mixin(Commands.class)
public abstract class CommandsMixin {

    @Inject(method = "registerVanillaCommands", at = @At("TAIL"))
    private static void craftmine$registerForkCommands(CommandDispatcher<CommandSourceStack> dispatcher,
            Commands.CommandSelection commandSelection, CommandBuildContext context, CallbackInfo ci) {
        LevelCommand.register(dispatcher, context);
        UnlockCommand.register(dispatcher, context);
        RoomCommand.register(dispatcher);
        UnlockWorldEffectCommand.register(dispatcher, context);
    }
}
