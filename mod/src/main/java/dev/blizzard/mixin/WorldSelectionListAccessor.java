package dev.blizzard.mixin;

import java.util.List;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldSelectionList.class)
public interface WorldSelectionListAccessor {
    /** Null while it is loading for the first time. */
    @Accessor("currentlyDisplayedLevels")
    List<LevelSummary> blizzard$levels();
}
