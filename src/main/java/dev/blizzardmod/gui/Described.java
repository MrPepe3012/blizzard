package dev.blizzardmod.gui;

import net.minecraft.network.chat.Component;

/** A widget whose description is shown at the bottom of the menu while it is hovered or focused. */
interface Described {
    Component description();
}
