package dev.blizzard.test;

import dev.blizzard.options.OptionsHub;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

public class OptionsStatesTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        System.out.println("TITLE SCREEN REACHED, connected=" + OptionsHub.sync().isPresent());
    }
}
