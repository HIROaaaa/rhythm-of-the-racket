package io.github.hiroaaaa.ballsports.sport.volleyball;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.match.volleyball.VolleyballRuleConfig;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;

public final class VolleyCourt {
    public static final VolleyballRuleConfig RULE = VolleyballRuleConfig.INDOOR;
    public static final VolleyballRuleConfig BEACH = VolleyballRuleConfig.BEACH;
    public final VolleyballRuleConfig rule;
    public final Vec3d center;
    public final boolean x;
    private final BlockPos firstPost, lastPost;

    public VolleyCourt(Vec3d center, boolean x) {
        this(center,x,RULE);
    }

    public VolleyCourt(Vec3d center, boolean x, VolleyballRuleConfig rule) {
        this.rule = rule;
        this.center = center;
        this.x = x;
        int half = rule.width / 2 + 1;
        this.firstPost = BlockPos.ofFloored(at(0,1,-half));
        this.lastPost = BlockPos.ofFloored(at(0,1,half));
    }

    public double u(Vec3d p) { return x ? p.x - center.x : p.z - center.z; }
    public double w(Vec3d p) { return x ? p.z - center.z : p.x - center.x; }
    public Vec3d at(double u, double h, double w) { return center.add(x ? u : w, h, x ? w : u); }
    public boolean near(Vec3d p) {
        return Math.abs(u(p)) <= rule.length / 2 + 4 && Math.abs(w(p)) <= rule.width / 2 + 4
                && Math.abs(p.y - center.y) < 6;
    }

    private static final ThreadLocal<Boolean> CLEARING = new ThreadLocal<>();
    private static final long COURT_CACHE_TTL_TICKS = 60L;
    private static final int COURT_CACHE_MAX_ENTRIES = 512;
    private static final java.util.Map<World, java.util.Map<Long, CacheEntry>> COURT_CACHE =
            new java.util.WeakHashMap<World, java.util.Map<Long, CacheEntry>>();

    private static final class CacheEntry {
        final VolleyCourt court;
        final long expiresAtTick;

        CacheEntry(VolleyCourt court, long expiresAtTick) {
            this.court = court;
            this.expiresAtTick = expiresAtTick;
        }
    }

    public static void clearWorldCache(World world) {
        if (world == null) return;
        synchronized (COURT_CACHE) {
            COURT_CACHE.remove(world);
        }
    }

    public static void clearAllCaches() {
        synchronized (COURT_CACHE) {
            COURT_CACHE.clear();
        }
    }

    public static BlockPos tile(BlockPos origin, boolean x, int u, int w) {
        return x ? origin.add(-u,0,w) : origin.add(w,0,u);
    }

    private interface Piece {
        void set(BlockPos pos, BlockState state);
    }

    public enum Layer { SANDSTONE, RIM, SAND, WOOD }

    public interface DeckSink {
        void set(BlockPos pos, Layer layer, int panel);
    }

    public static void deck(BlockPos origin, boolean x, VolleyballRuleConfig rule, DeckSink sink) {
        for (int u=-rule.halfDeckLength(); u<=rule.halfDeckLength(); u++) {
            for (int w=-rule.halfDeckWidth(); w<=rule.halfDeckWidth(); w++) {
                BlockPos pos = tile(origin,x,u,w);
                if (rule == BEACH) {
                    sink.set(pos.down(),Layer.SANDSTONE,0);
                    boolean rim = Math.abs(u) == rule.halfDeckLength() || Math.abs(w) == rule.halfDeckWidth();
                    sink.set(pos,rim ? Layer.RIM : Layer.SAND,rim ? 1 : rule.panel(u,w));
                } else {
                    sink.set(pos,Layer.WOOD,rule.panel(u,w));
                }
            }
        }
    }

    private static void each(BlockPos origin, boolean x, VolleyballRuleConfig rule, Piece piece) {
        deck(origin,x,rule,(pos,layer,panel) -> {
            Block block = layer == Layer.WOOD ? ModBlocks.VOLLEY_FLOOR :
                    layer == Layer.SAND ? ModBlocks.BEACH_SAND : ModBlocks.BEACH_BASE;
            piece.set(pos,part(block,x,panel));
        });
        if (rule == BEACH) {
            for (int u : new int[]{-6,-5,-4,4,5,6}) {
                piece.set(tile(origin,x,u,-rule.halfDeckWidth()).up(), Blocks.OAK_STAIRS.getDefaultState()
                        .with(net.minecraft.block.StairsBlock.FACING,x ? Direction.NORTH : Direction.WEST));
            }
        }
        int side = rule.width/2;
        for (int w=-side-1; w<=side+1; w++) {
            BlockPos pos = tile(origin,x,0,w);
            if (Math.abs(w) <= side) {
                int edge = w == -side ? 3 : w == side ? 5 : 0;
                piece.set(pos.up(2),part(ModBlocks.VOLLEY_NET,x,w == 0 ? 2 : edge));
                piece.set(pos.up(3),part(ModBlocks.VOLLEY_NET,x,edge+1));
            } else if (Math.abs(w) == side+1) {
                for (int layer=0;layer<3;layer++)
                    piece.set(pos.up(layer+1),part(ModBlocks.VOLLEY_POST,x,layer+(w>0 ? 3 : 0)));
            }
        }
    }

    private static BlockState part(Block block, boolean x, int part) {
        return block.getDefaultState().with(VolleySurface.X,x).with(VolleySurface.PART,part);
    }

    private static BlockPos board(BlockPos origin, boolean x) {
        return tile(origin,x,0,BEACH.halfDeckWidth()).up();
    }

    public static void place(World world, BlockPos origin, boolean x, VolleyballRuleConfig rule) {
        each(origin,x,rule,(p,s) -> io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper
                .setBlockIfBreakable(world,p,s,Block.NOTIFY_LISTENERS));
        if (rule == BEACH) {
            BlockPos p = board(origin,x);
            io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper.setBlockIfBreakable(
                    world,p,ModBlocks.SCOREBOARD.getDefaultState().with(
                            io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock.FACING,x ? Direction.NORTH : Direction.WEST),
                    Block.NOTIFY_ALL);
            if (LoadedBlocks.entity(world, p) instanceof io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity) {
                ((io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity)LoadedBlocks.entity(world, p)).configureForVolleyball();
            }
        }
        clearWorldCache(world);
    }

    static VolleyballRuleConfig remove(World world, BlockPos pos, BlockState state) {
        if (Boolean.TRUE.equals(CLEARING.get())) return null;
        boolean x = state.get(VolleySurface.X);
        int index = state.get(VolleySurface.PART);
        BlockPos floor = state.isOf(ModBlocks.VOLLEY_NET) ? pos.down(VolleySurface.Net.upper(index) ? 3 : 2)
                : state.isOf(ModBlocks.VOLLEY_POST) ? pos.down(index%3+1)
                : state.isOf(ModBlocks.BEACH_BASE) && index == 0 ? pos.up() : pos;
        if (!world.isChunkLoaded(floor)) return null;
        BlockState surface = floor.equals(pos) ? state : world.getBlockState(floor);
        VolleyballRuleConfig rule = surface.isOf(ModBlocks.BEACH_SAND) || surface.isOf(ModBlocks.BEACH_BASE) ? BEACH : RULE;
        BlockState anchor = part(rule == BEACH ? ModBlocks.BEACH_SAND : ModBlocks.VOLLEY_FLOOR,x,6);
        BlockPos core = state == anchor ? pos : null;
        for (int u=-rule.halfDeckLength();core == null && u<=rule.halfDeckLength();u++) {
            for (int w=-rule.halfDeckWidth();w<=rule.halfDeckWidth();w++) {
                BlockPos p = tile(floor,x,-u,-w);
                if (world.isChunkLoaded(p) && world.getBlockState(p) == anchor) {
                    core = p;
                    break;
                }
            }
        }
        if (core == null) return null;
        CLEARING.set(true);
        try {
            VolleyCourt court = new VolleyCourt(Vec3d.ofBottomCenter(core.up()),x,rule);
            ScoreboardMatchRegistry.closeVolleyCourt(world,court.center);
            if (world instanceof net.minecraft.server.world.ServerWorld)
                VolleyPractice.stop((net.minecraft.server.world.ServerWorld)world,court);
            if (rule == BEACH && world.isChunkLoaded(board(core,x)) && world.getBlockState(board(core,x)).isOf(ModBlocks.SCOREBOARD))
                world.removeBlock(board(core,x),false);
            each(core,x,rule,(p,s) -> {
                if (!p.equals(pos) && world.isChunkLoaded(p) && world.getBlockState(p) == s)
                    world.setBlockState(p,Blocks.AIR.getDefaultState(),Block.NOTIFY_LISTENERS);
            });
        } finally {
            CLEARING.remove();
            clearWorldCache(world);
        }
        return rule;
    }

    public boolean isLoaded(World world) {
        // Both nets run along one axis and span ten blocks, so only the post chunks can be involved.
        return world.isChunkLoaded(firstPost) && world.isChunkLoaded(lastPost);
    }

    public boolean intact(World world) {
        return isLoaded(world) && intactLoaded(world);
    }

    boolean intactLoaded(World world) {
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int i = 1; i <= rule.width / 2 * 2 + 1; i++) {
            p.set(firstPost.getX() + (x ? 0 : i), firstPost.getY(), firstPost.getZ() + (x ? i : 0));
            if (!world.getBlockState(p).isOf(ModBlocks.VOLLEY_NET)
                    || !world.getBlockState(p.move(Direction.UP)).isOf(ModBlocks.VOLLEY_NET)
                    || !world.getBlockState(p.move(Direction.DOWN,3)).isOf(rule == BEACH ? ModBlocks.BEACH_SAND : ModBlocks.VOLLEY_FLOOR)) return false;
        }
        return world.getBlockState(firstPost).isOf(ModBlocks.VOLLEY_POST)
                && world.getBlockState(lastPost).isOf(ModBlocks.VOLLEY_POST);
    }

    public static VolleyCourt find(World world, Vec3d pos) {
        if (world == null || pos == null) return null;
        int bx = MathHelper.floor(pos.x);
        int by = MathHelper.floor(pos.y);
        int bz = MathHelper.floor(pos.z);
        long key = (((long) (bx >> 3)) << 32) ^ (((long) (bz >> 3)) & 0xffffffffL);
        long now = world.getTime();
        synchronized (COURT_CACHE) {
            java.util.Map<Long, CacheEntry> byRegion = COURT_CACHE.get(world);
            if (byRegion != null) {
                CacheEntry cached = byRegion.get(Long.valueOf(key));
                if (cached != null && now <= cached.expiresAtTick) {
                    if (cached.court == null) {
                        return null;
                    }
                    if (cached.court.intact(world)) {
                        return cached.court;
                    }
                    byRegion.remove(Long.valueOf(key));
                }
            }
        }
        VolleyCourt best = null;
        double distance = Double.MAX_VALUE;
        BlockPos.Mutable probe = new BlockPos.Mutable();
        for (int dx = -14; dx <= 14; dx++) {
            for (int dz = -14; dz <= 14; dz++) {
                int tx = bx + dx;
                int tz = bz + dz;
                probe.set(tx, by, tz);
                if (!world.isChunkLoaded(probe)) continue;
                for (int dy = -3; dy <= 2; dy++) {
                    probe.set(tx, by + dy, tz);
                    net.minecraft.block.BlockState state = world.getBlockState(probe);
                    if (!state.isOf(ModBlocks.VOLLEY_NET) || state.get(VolleySurface.PART) != 2) continue;
                    VolleyCourt c = new VolleyCourt(Vec3d.ofBottomCenter(probe.down()), state.get(VolleySurface.X),
                            world.getBlockState(probe.down(2)).isOf(ModBlocks.BEACH_SAND) ? BEACH : RULE);
                    double d = c.center.squaredDistanceTo(pos);
                    if (d < distance && c.intact(world)) {
                        best = c;
                        distance = d;
                    }
                }
            }
        }
        synchronized (COURT_CACHE) {
            java.util.Map<Long, CacheEntry> byRegion = COURT_CACHE.computeIfAbsent(world,
                    w -> new java.util.HashMap<Long, CacheEntry>());
            if (byRegion.size() >= COURT_CACHE_MAX_ENTRIES) {
                byRegion.clear();
            }
            byRegion.put(Long.valueOf(key), new CacheEntry(best, now + COURT_CACHE_TTL_TICKS));
        }
        return best;
    }
}
