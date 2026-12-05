package dev.ragdoll.forge.body;

import dev.ragdoll.forge.entity.DroppedWeaponEntity;
import dev.ragdoll.forge.mixin.ItemEntityAccessor;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Spatial-hash merging for physical dropped items, mirroring vanilla stack-merge rules
 * across rigid-body separation and small height offsets.
 */
public final class ItemMerging {
    private ItemMerging() {}

    static final double HORIZONTAL_RADIUS = 1.25;
    static final double HORIZONTAL_RADIUS_SQ = HORIZONTAL_RADIUS * HORIZONTAL_RADIUS;
    static final double VERTICAL_RADIUS = 0.85;
    private static final double CELL_SIZE = 1.5;
    private static final int INFINITE_PICKUP_DELAY = 32767;
    private static final int INFINITE_LIFETIME = -32768;

    private record Entry(DropWorld world, ItemEntity item, ItemPhysics.State state, Vec3 pos, int cx, int cy, int cz) {}

    /** Matches vanilla ItemEntityRenderer.getRenderAmount count tiers. */
    public static int renderStackCount(int count) {
        if (count > 48) return 5;
        if (count > 32) return 4;
        if (count > 16) return 3;
        if (count > 1) return 2;
        return 1;
    }

    static boolean withinRange(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return dx * dx + dz * dz <= HORIZONTAL_RADIUS_SQ && Math.abs(a.y - b.y) <= VERTICAL_RADIUS;
    }

    static int transferAmount(int targetCount, int sourceCount, int maxStackSize) {
        if (targetCount <= 0 || sourceCount <= 0 || targetCount >= maxStackSize) return 0;
        return Math.min(maxStackSize - targetCount, sourceCount);
    }

    static boolean preferFirstAsSurvivor(int countA, boolean sleepA, int ageA, int idA,
                                         int countB, boolean sleepB, int ageB, int idB) {
        if (countA != countB) return countA > countB;
        if (sleepA != sleepB) return sleepA;
        if (ageA != ageB) return ageA > ageB;
        return idA < idB;
    }

    static boolean isMergable(ItemEntity item) {
        if (item == null || !item.isAlive() || item.isRemoved()) return false;
        ItemEntityAccessor acc = (ItemEntityAccessor) item;
        if (acc.activeragdoll$pickupDelay() == INFINITE_PICKUP_DELAY) return false;
        int age = item.getAge();
        if (age == INFINITE_LIFETIME || age >= item.lifespan) return false;
        ItemStack stack = item.getItem();
        return !stack.isEmpty() && stack.getCount() < stack.getMaxStackSize();
    }

    static boolean canMergePair(ItemEntity a, ItemEntity b) {
        if (a == b || a.getClass() != b.getClass()) return false;
        if (a instanceof DroppedWeaponEntity da && b instanceof DroppedWeaponEntity db
                && Math.abs(da.handScale() - db.handScale()) >= 1e-3f) {
            return false;
        }
        if (!Objects.equals(((ItemEntityAccessor) a).activeragdoll$target(),
                ((ItemEntityAccessor) b).activeragdoll$target())) {
            return false;
        }
        ItemStack sa = a.getItem();
        ItemStack sb = b.getItem();
        return ItemStack.isSameItemSameTags(sa, sb) && sa.areCapsCompatible(sb);
    }

    private static boolean hasClearLine(ServerLevel level, ItemEntity context, Vec3 a, Vec3 b) {
        if (a.distanceToSqr(b) <= 1e-6) return true;
        var hit = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
        return hit.getType() == HitResult.Type.MISS;
    }

    static int mergeLevel(ServerLevel level, Collection<DropWorld> worlds) {
        List<Entry> entries = new ArrayList<>();
        for (DropWorld world : worlds) {
            for (var mapEntry : world.items().entrySet()) {
                ItemEntity item = mapEntry.getKey();
                ItemPhysics.State state = mapEntry.getValue();
                if (!isMergable(item)) continue;
                Vec3 pos = state != null && state.active() ? state.center(1) : item.position();
                if (pos == null) continue;
                int cx = Mth.floor(pos.x / CELL_SIZE);
                int cy = Mth.floor(pos.y / CELL_SIZE);
                int cz = Mth.floor(pos.z / CELL_SIZE);
                entries.add(new Entry(world, item, state, pos, cx, cy, cz));
            }
        }
        if (entries.size() < 2) return 0;

        Long2ObjectOpenHashMap<List<Entry>> grid = new Long2ObjectOpenHashMap<>(entries.size());
        for (Entry entry : entries) {
            long cellKey = BlockPos.asLong(entry.cx, entry.cy, entry.cz);
            List<Entry> bucket = grid.get(cellKey);
            if (bucket == null) {
                bucket = new ArrayList<>(4);
                grid.put(cellKey, bucket);
            }
            bucket.add(entry);
        }

        int mergedCount = 0;
        for (Entry a : entries) {
            if (!isMergable(a.item)) continue;
            cellLoop:
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        List<Entry> bucket = grid.get(BlockPos.asLong(a.cx + dx, a.cy + dy, a.cz + dz));
                        if (bucket == null) continue;
                        for (Entry b : bucket) {
                            if (a.item == b.item || !isMergable(b.item)) continue;
                            if (!canMergePair(a.item, b.item) || !withinRange(a.pos, b.pos)) continue;
                            if (!hasClearLine(level, a.item, a.pos, b.pos)) continue;

                            ItemStack sa = a.item.getItem();
                            ItemStack sb = b.item.getItem();
                            boolean firstSurvives = preferFirstAsSurvivor(
                                    sa.getCount(), a.state != null && a.state.sleeping(), a.item.getAge(), a.item.getId(),
                                    sb.getCount(), b.state != null && b.state.sleeping(), b.item.getAge(), b.item.getId());
                            Entry targetEntry = firstSurvives ? a : b;
                            Entry sourceEntry = firstSurvives ? b : a;
                            ItemEntity target = targetEntry.item;
                            ItemEntity source = sourceEntry.item;
                            ItemStack tStack = target.getItem();
                            ItemStack sStack = source.getItem();

                            int moved = transferAmount(tStack.getCount(), sStack.getCount(), tStack.getMaxStackSize());
                            if (moved <= 0) continue;

                            ItemEntityAccessor tAcc = (ItemEntityAccessor) target;
                            ItemEntityAccessor sAcc = (ItemEntityAccessor) source;
                            target.setItem(tStack.copyWithCount(tStack.getCount() + moved));
                            target.setPickUpDelay(Math.max(tAcc.activeragdoll$pickupDelay(), sAcc.activeragdoll$pickupDelay()));
                            tAcc.activeragdoll$setAge(Math.min(target.getAge(), source.getAge()));

                            if (moved >= sStack.getCount()) {
                                source.setItem(ItemStack.EMPTY);
                                sourceEntry.world.remove(source, sourceEntry.state);
                                source.discard();
                            } else {
                                source.setItem(sStack.copyWithCount(sStack.getCount() - moved));
                            }
                            mergedCount++;
                            if (!isMergable(a.item)) break cellLoop;
                        }
                    }
                }
            }
        }
        return mergedCount;
    }
}
