package com.runemagic;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/** 3D-модель заклинания. Только картинка: урон считает SpellEngine. */
public class SpellVisual extends Entity {
    private static final EntityDataAccessor<Integer> MODEL = SynchedEntityData.defineId(SpellVisual.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(SpellVisual.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(SpellVisual.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Vector3f> DIR = SynchedEntityData.defineId(SpellVisual.class, EntityDataSerializers.VECTOR3);
    private int life = 20, steps;
    private double tx, ty, tz;

    public SpellVisual(EntityType<?> type, Level level) {
        super(type, level);
        noPhysics = true;
        noCulling = true;
    }
    void setup(Spells.Model model, int color, float scale, Vector3f dir, int life) {
        entityData.set(MODEL, model.ordinal());
        entityData.set(COLOR, color);
        entityData.set(SCALE, scale);
        entityData.set(DIR, dir);
        this.life = life;
    }
    Spells.Model model() { return Spells.Model.values()[entityData.get(MODEL)]; }
    int color() { return entityData.get(COLOR); }
    float scale() { return entityData.get(SCALE); }
    Vector3f dir() { return entityData.get(DIR); }

    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 96 * 96; }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (tickCount > life) discard();
        } else if (steps > 0) {
            setPos(getX() + (tx - getX()) / steps, getY() + (ty - getY()) / steps, getZ() + (tz - getZ()) / steps);
            steps--;
        }
    }
    @Override public void lerpTo(double x, double y, double z, float yRot, float xRot, int n, boolean teleport) {
        tx = x; ty = y; tz = z; steps = Math.max(1, n);
    }
    @Override protected void defineSynchedData() {
        entityData.define(MODEL, 0);
        entityData.define(COLOR, 0xFFFFFF);
        entityData.define(SCALE, 1f);
        entityData.define(DIR, new Vector3f(0, 1, 0));
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return new ClientboundAddEntityPacket(this); }
}
