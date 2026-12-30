package io.github.hiroaaaa.ballsports.neoforge.client;

import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.util.math.Box;

public final class NeoForgeMoleRouletteRenderer extends MoleRouletteRenderer {
    public NeoForgeMoleRouletteRenderer(BlockEntityRendererFactory.Context context) {
        super(context);
    }

    @Override
    public Box getRenderBoundingBox(MoleRouletteBlockEntity machine) {
        if (machine.getClientView() != null && machine.getClientView().phase.isResolve())
            return new Box(machine.getPos()).expand(8, 4, 8).stretch(0, 4, 0);
        return new Box(machine.getPos()).expand(1.1, 0, 1.1).stretch(0, 6, 0);
    }
}
