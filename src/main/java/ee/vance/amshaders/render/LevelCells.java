package ee.vance.amshaders.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** The blocks of the world for {@link LightCover}. Holds the last chunk, so it is let go after each map. Render thread. */
final class LevelCells implements LightCover.Cells {
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private ClientLevel level;
    private LevelChunk chunk;
    private int chunkX, chunkZ;

    void level(ClientLevel now) {
        level = now;
        chunk = null;
    }

    @Override
    public boolean opaque(int x, int y, int z) {
        if (level == null) return false;
        int cx = x >> 4, cz = z >> 4;
        if (chunk == null || chunkX != cx || chunkZ != cz) {
            chunk = level.getChunkSource().getChunk(cx, cz, false);
            if (chunk == null) return false;
            chunkX = cx;
            chunkZ = cz;
        }
        pos.set(x, y, z);
        BlockState s = chunk.getBlockState(pos);
        return s.canOcclude() && s.isSolidRender(level, pos) && s.getLightBlock(level, pos) >= 15
                && !s.hasBlockEntity() && s.isCollisionShapeFullBlock(level, pos);
    }
}
