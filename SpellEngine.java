package com.runemagic;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;

public final class SpellEngine {
    private static final String TAG = "runemagic_held";

    private interface Task { boolean tick(); /* false = закончено */ }
    private record Running(ServerLevel level, ServerPlayer owner, Task task) {}
    private static final List<Running> TASKS = new ArrayList<>(), PENDING = new ArrayList<>();

    private static final String UNTIL = "runemagic_until", OWNER = "runemagic_owner", STASIS = "runemagic_stasis";
    private record Temp(ServerLevel level, BlockPos pos, Block block, long until) {}
    private static final List<Temp> WALLS = new ArrayList<>();

    private static SpellVisual vis(ServerLevel l, Spells.Model m, int color, float scale, Vec3 at, Vec3 dir, int life) {
        SpellVisual v = new SpellVisual(RuneMagic.VISUAL.get(), l);
        v.setPos(at);
        v.setup(m, color, scale, dir.toVector3f(), life);
        l.addFreshEntity(v);
        return v;
    }

    static Spells.Held held(ServerPlayer p) { return Spells.Held.decode(p.getPersistentData().getIntArray(TAG)); }
    private static void set(ServerPlayer p, Spells.Held h) {
        p.getPersistentData().putIntArray(TAG, h.encode());
        Net.toClient(p, h);
    }

    static void handle(ServerPlayer p, int action) {
        if (!p.isAlive() || p.isSpectator()) return;
        Spells.Held h = held(p);
        if (action >= 0 && action < Spells.BASE) {
            Spells.Held next = h.combine(action);
            set(p, next);
            p.displayClientMessage(Component.literal("§b" + next.name()), true);
            sound(p.serverLevel(), p.position(), SoundEvents.ENCHANTMENT_TABLE_USE, 1.2f);
        } else if (action == Net.CANCEL && !h.isEmpty()) {
            set(p, Spells.Held.EMPTY);
            p.displayClientMessage(Component.literal("§7Заклинание отменено"), true);
            sound(p.serverLevel(), p.position(), SoundEvents.FIRE_EXTINGUISH, 1.5f);
        } else if (action == Net.CAST && !h.isEmpty()) {
            set(p, Spells.Held.EMPTY);
            p.swing(InteractionHand.MAIN_HAND, true);
            int i = 0;
            for (int id : h.parts()) {
                // части комбинации расходятся веером
                double angle = (i++ - (h.parts().size() - 1) / 2.0) * 7;
                cast(p, Spells.ALL.get(id), h.power(), angle);
            }
        }
    }

    private static void later(ServerPlayer p, ServerLevel l, Task t) { PENDING.add(new Running(l, p, t)); }

    private static void cast(ServerPlayer p, Spells.Spell s, float power, double angle) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition();
        Vec3 dir = p.getLookAngle().yRot((float) Math.toRadians(angle));
        float radius = s.radius() * (1 + (power - 1) * 0.5f);
        sound(level, p.position(), SoundEvents.EVOKER_CAST_SPELL, 1f);
        switch (s.kind()) {
            case BOLT -> bolt(p, level, s, power, radius, eye, dir.scale(1.2));
            case VOLLEY -> {
                int n = 2 + (int) (power * 2);
                for (int k = 0; k < n; k++)
                    bolt(p, level, s, power * 0.6f, 1.5f, eye, dir.yRot((k - (n - 1) / 2f) * 0.12f).scale(1.6));
            }
            case HOMING -> {
                int n = 2 + (int) (power * 2);
                for (int k = 0; k < n; k++)
                    missile(p, level, s, power * 0.6f, eye, dir.yRot((k - (n - 1) / 2f) * 0.6f).add(0, 0.3, 0).scale(0.6));
            }
            case CHAIN -> chain(p, level, s, power, eye, dir);
            case WAVE -> wave(p, level, s, power, radius, dir);
            case WALL -> wall(p, level, s, power, radius, dir);
            case ORBIT -> orbit(p, level, s, power);
            case SUMMON -> summon(p, level, s, power);
            case STASIS -> {
                vis(level, Spells.Model.RING, s.color(), radius, p.position(), dir, 20);
                for (LivingEntity e : near(p, level, p.position(), radius)) {
                    hit(p, e, s, power, p.position());
                    vis(level, Spells.Model.CRYSTAL, s.color(), 1.2f, e.position().add(0, e.getBbHeight() + 0.5, 0), dir, 120);
                    if (e instanceof Mob m && !m.isNoAi()) {
                        m.setNoAi(true);
                        m.getPersistentData().putLong(STASIS, level.getGameTime() + 120);
                    } else debuff(p, e, MobEffects.MOVEMENT_SLOWDOWN, 100, 6);
                }
            }
            case BEAM -> {
                Vec3 end = block(p, eye, eye.add(dir.scale(40))).getLocation();
                Vec3 start = eye.add(dir.scale(0.8)).add(0, -0.3, 0);
                vis(level, Spells.Model.BEAM, s.color(), radius, start, end.subtract(start), 10);
                for (double d = 1; d < eye.distanceTo(end); d += 2) trail(level, s, eye.add(dir.scale(d)), 1, 0.1);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(radius), t -> valid(p, t)))
                    if (e.getBoundingBox().inflate(radius * 0.5).clip(eye, end).isPresent()) hit(p, e, s, power, eye);
                if (s.has("BOLT")) lightning(p, level, end);
                blocks(p, level, s, end, 1);
            }
            case NOVA -> {
                vis(level, Spells.Model.RING, s.color(), radius, p.position(), dir, 14);
                trail(level, s, p.position().add(0, 0.5, 0), 60, radius * 0.4);
                area(p, level, s, power, p.position(), radius);
                if (s.has("HEALSELF")) p.heal(6 * power);
            }
            case ZONE -> {
                Vec3[] at = {target(p, eye, dir)};
                int[] age = {0};
                Spells.Model model = s.model();
                SpellVisual shape = model == Spells.Model.ORB ? null
                        : vis(level, model, s.color(), model == Spells.Model.TORNADO ? radius / 5 : 1f, at[0], dir, 120);
                Vec3 step = dir.multiply(1, 0, 1).normalize().scale(0.12);
                later(p, level, () -> {
                    if (s.has("MOVE")) {
                        at[0] = at[0].add(step);
                        if (shape != null) shape.setPos(at[0]);
                    }
                    Vec3 c = at[0];
                    if (age[0] % 20 == 0) vis(level, Spells.Model.RING, s.color(), radius, c, dir, 18);
                    for (int i = 0; i < 8; i++) {
                        double a = level.random.nextDouble() * Math.PI * 2, r = level.random.nextDouble() * radius;
                        trail(level, s, c.add(Math.cos(a) * r, level.random.nextDouble() * 2.5, Math.sin(a) * r), 1, 0.1);
                    }
                    if (s.has("PULL"))
                        for (LivingEntity e : near(p, level, c, radius)) {
                            Vec3 to = c.add(0, 1, 0).subtract(e.position());
                            if (to.lengthSqr() > 0.5) push(e, to.normalize().scale(0.12));
                        }
                    if (age[0] % 20 == 0) {
                        area(p, level, s, power * 0.6f, c, radius);
                        if (s.has("HEALSELF") && p.position().distanceTo(c) <= radius) p.heal(2 * power);
                    }
                    return ++age[0] < 120;
                });
            }
            case SELF -> {
                if (s.has("HEAL")) p.heal(10 * power);
                if (s.has("REGEN")) buff(p, MobEffects.REGENERATION, 200, 1);
                if (s.has("DOUSE")) p.clearFire();
                if (s.has("SHIELD")) {
                    buff(p, MobEffects.ABSORPTION, 600, (int) (1 + power));
                    buff(p, MobEffects.DAMAGE_RESISTANCE, 300, 1);
                    buff(p, MobEffects.FIRE_RESISTANCE, 300, 0);
                }
                if (s.has("FLIGHT")) {
                    buff(p, MobEffects.SLOW_FALLING, 400, 0);
                    buff(p, MobEffects.JUMP, 400, 3);
                    buff(p, MobEffects.MOVEMENT_SPEED, 400, 2);
                    push(p, new Vec3(0, 1.1, 0));
                    SpellVisual wings = vis(level, Spells.Model.WINGS, s.color(), 1, p.position().add(0, 1.1, 0), dir, 400);
                    int[] time = {0};
                    later(p, level, () -> {
                        double yaw = Math.toRadians(p.yBodyRot);
                        wings.setPos(p.position().add(0, 1.1, 0));
                        wings.setup(Spells.Model.WINGS, s.color(), 1, new org.joml.Vector3f((float) -Math.sin(yaw), 0, (float) Math.cos(yaw)), 400);
                        return ++time[0] < 400;
                    });
                }
                trail(level, s, p.position().add(0, 1, 0), 60, 0.7);
            }
            case BLINK -> {
                Vec3 from = p.position();
                BlockHitResult hr = block(p, eye, eye.add(dir.scale(16)));
                Vec3 to = hr.getLocation().subtract(dir.scale(0.8)).subtract(0, p.getEyeHeight(), 0);
                // не телепортируем внутрь блоков
                for (int i = 0; i < 20 && !level.noCollision(p, p.getBoundingBox().move(to.subtract(from))); i++)
                    to = to.add(from.subtract(to).scale(0.1));
                if (level.noCollision(p, p.getBoundingBox().move(to.subtract(from)))) {
                    area(p, level, s, power, from, radius);
                    trail(level, s, from.add(0, 1, 0), 50, 0.5);
                    p.teleportTo(to.x, to.y, to.z);
                    p.resetFallDistance();
                    trail(level, s, to.add(0, 1, 0), 50, 0.5);
                }
            }
            case SKYFALL -> {
                Vec3 c = target(p, eye, dir);
                int[] age = {0};
                later(p, level, () -> {
                    if (age[0] % 8 == 0) {
                        Vec3 at = c.add((level.random.nextDouble() - 0.5) * radius, 0, (level.random.nextDouble() - 0.5) * radius);
                        if (s.has("BOLT")) {
                            lightning(p, level, at);
                            vis(level, Spells.Model.BEAM, s.color(), 2, at, new Vec3(0, 20, 0), 10);
                            area(p, level, s, power, at, 3);
                        } else {
                            bolt(p, level, s, power, 3.5f, at.add(0, 18, 0), new Vec3(0, -1.2, 0));
                        }
                    }
                    return ++age[0] < 40;
                });
            }
        }
    }

    private static void bolt(ServerPlayer p, ServerLevel level, Spells.Spell s, float power, float radius, Vec3 start, Vec3 vel) {
        Vec3[] pos = {start};
        int[] age = {0};
        Spells.Model model = s.model();
        SpellVisual shape = vis(level, model, s.color(), model == Spells.Model.METEOR || s.has("EXPLODE") ? 1.4f : 1f, start, vel, 60);
        later(p, level, () -> {
            Vec3 from = pos[0], to = from.add(vel);
            if (!level.isLoaded(BlockPos.containing(to))) { shape.discard(); return false; }
            BlockHitResult hr = block(p, from, to);
            Vec3 end = hr.getLocation();
            boolean impact = hr.getType() != HitResult.Type.MISS;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(1), t -> valid(p, t)))
                if (e.getBoundingBox().inflate(0.4).clip(from, end).isPresent()) { impact = true; end = e.getBoundingBox().getCenter(); break; }
            trail(level, s, end, 3, 0.15);
            if (!impact && ++age[0] < 50) { pos[0] = to; shape.setPos(to); return true; }
            shape.discard();
            vis(level, Spells.Model.RING, s.color(), radius, end, vel, 10);
            trail(level, s, end, 60, radius * 0.4);
            area(p, level, s, power, end, radius);
            blocks(p, level, s, end, (int) radius);
            if (s.has("EXPLODE")) {
                level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, end.x, end.y, end.z, 1, 0, 0, 0, 0);
                sound(level, end, SoundEvents.GENERIC_EXPLODE, 1f);
            }
            return false;
        });
    }

    private static void missile(ServerPlayer p, ServerLevel level, Spells.Spell s, float power, Vec3 start, Vec3 vel) {
        Vec3[] pos = {start}, v = {vel};
        int[] age = {0};
        SpellVisual shape = vis(level, Spells.Model.SKULL, s.color(), 1, start, vel, 100);
        later(p, level, () -> {
            Vec3 from = pos[0];
            LivingEntity goal = near(p, level, from, 20).stream()
                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(from))).orElse(null);
            if (goal != null && age[0] > 5)
                v[0] = v[0].scale(0.75).add(goal.getBoundingBox().getCenter().subtract(from).normalize().scale(0.25));
            Vec3 to = from.add(v[0]);
            BlockHitResult hr = block(p, from, to);
            boolean touch = goal != null && goal.getBoundingBox().inflate(0.5).clip(from, to).isPresent();
            if (touch || hr.getType() != HitResult.Type.MISS || ++age[0] > 90) {
                Vec3 end = touch ? goal.getBoundingBox().getCenter() : hr.getLocation();
                area(p, level, s, power, end, 2);
                trail(level, s, end, 30, 0.6);
                shape.discard();
                return false;
            }
            pos[0] = to;
            shape.setPos(to);
            shape.setup(Spells.Model.SKULL, s.color(), 1, v[0].toVector3f(), 100);
            trail(level, s, from, 1, 0.05);
            return true;
        });
    }

    private static void chain(ServerPlayer p, ServerLevel level, Spells.Spell s, float power, Vec3 eye, Vec3 dir) {
        Vec3 end = block(p, eye, eye.add(dir.scale(30))).getLocation();
        LivingEntity next = level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(2),
                        e -> valid(p, e) && e.getBoundingBox().inflate(1.2).clip(eye, end).isPresent())
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(eye))).orElse(null);
        Vec3 from = eye.add(dir.scale(0.8)).add(0, -0.3, 0);
        if (next == null) {
            vis(level, Spells.Model.BEAM, s.color(), 1, from, end.subtract(from), 10);
            return;
        }
        Set<LivingEntity> done = new HashSet<>();
        for (int i = 0; i < 4 + (int) power && next != null; i++) {
            LivingEntity e = next;
            Vec3 to = e.getBoundingBox().getCenter();
            vis(level, Spells.Model.BEAM, s.color(), 1.3f, from, to.subtract(from), 12);
            done.add(e);
            hit(p, e, s, power, from);
            trail(level, s, to, 20, 0.4);
            from = to;
            next = near(p, level, to, 7).stream().filter(x -> !done.contains(x))
                    .min(Comparator.comparingDouble(x -> x.distanceToSqr(to))).orElse(null);
        }
        sound(level, from, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.5f);
    }

    private static void wave(ServerPlayer p, ServerLevel level, Spells.Spell s, float power, float radius, Vec3 look) {
        Vec3 dir = new Vec3(look.x, 0, look.z).normalize();
        float width = radius * 0.5f;
        Vec3[] pos = {p.position().add(dir.scale(1.5))};
        int[] age = {0};
        Set<LivingEntity> done = new HashSet<>();
        SpellVisual shape = vis(level, Spells.Model.WAVE, s.color(), width, pos[0], dir, 30);
        later(p, level, () -> {
            Vec3 c = pos[0] = pos[0].add(dir.scale(0.7));
            shape.setPos(c);
            trail(level, s, c.add(0, 1, 0), 6, width * 0.5);
            for (LivingEntity e : near(p, level, c, width + 1))
                if (Math.abs(e.position().subtract(c).dot(dir)) < 1.2 && done.add(e)) hit(p, e, s, power, c.subtract(dir.scale(2)));
            blocks(p, level, s, c, 2);
            return ++age[0] < 28;
        });
    }

    private static void wall(ServerPlayer p, ServerLevel level, Spells.Spell s, float power, float radius, Vec3 look) {
        if (!p.mayBuild()) return;
        Vec3 dir = new Vec3(look.x, 0, look.z).normalize(), side = new Vec3(-dir.z, 0, dir.x);
        Vec3 middle = p.position().add(dir.scale(4));
        area(p, level, s, power, middle, radius);
        BlockState state = (s.has("FROST") ? Blocks.PACKED_ICE : Blocks.OBSIDIAN).defaultBlockState();
        int half = 2 + (int) power;
        for (int x = -half; x <= half; x++)
            for (int y = 0; y < 3; y++) {
                BlockPos pos = BlockPos.containing(middle.add(side.scale(x)).add(0, y + 0.1, 0));
                if (!level.mayInteract(p, pos) || !level.getBlockState(pos).canBeReplaced()
                        || !level.getFluidState(pos).isEmpty() || !level.isUnobstructed(state, pos, CollisionContext.empty())) continue;
                level.setBlockAndUpdate(pos, state);
                WALLS.add(new Temp(level, pos, state.getBlock(), level.getGameTime() + 200));
                trail(level, s, Vec3.atCenterOf(pos), 4, 0.5);
            }
    }

    private static void orbit(ServerPlayer p, ServerLevel level, Spells.Spell s, float power) {
        buff(p, MobEffects.ABSORPTION, 600, (int) power);
        buff(p, MobEffects.DAMAGE_RESISTANCE, 240, 1);
        List<SpellVisual> orbs = new ArrayList<>();
        for (int i = 0; i < 4; i++) orbs.add(vis(level, s.model(), s.color(), 1, p.position(), new Vec3(0, 0, 1), 240));
        int[] age = {0};
        later(p, level, () -> {
            for (int i = 0; i < orbs.size(); i++) {
                double a = age[0] * 0.18 + i * Math.PI / 2;
                Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
                Vec3 at = p.position().add(out.scale(2)).add(0, 1, 0);
                orbs.get(i).setPos(at);
                orbs.get(i).setup(s.model(), s.color(), 1, out.toVector3f(), 240);
                if (age[0] % 10 == 0)
                    for (LivingEntity e : near(p, level, at, 1)) {
                        e.hurt(p.damageSources().indirectMagic(p, p), 3 * power);
                        push(e, out.scale(0.6).add(0, 0.2, 0));
                    }
            }
            if (s.has("REFLECT"))
                for (Projectile pr : level.getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(3), x -> x.getOwner() != p)) {
                    pr.setDeltaMovement(pr.getDeltaMovement().scale(-1));
                    pr.setOwner(p);
                    pr.hurtMarked = true;
                }
            return ++age[0] < 240;
        });
    }

    private static void summon(ServerPlayer p, ServerLevel level, Spells.Spell s, float power) {
        boolean golem = s.has("GOLEM");
        int n = golem ? 1 : 2 + (int) power;
        for (int i = 0; i < n; i++) {
            Mob m = golem ? EntityType.IRON_GOLEM.create(level) : EntityType.WOLF.create(level);
            if (m == null) continue;
            m.moveTo(p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(1.5)));
            if (!level.noCollision(m)) m.moveTo(p.position());
            if (m instanceof Wolf w) w.tame(p);
            if (m instanceof IronGolem g) g.setPlayerCreated(true);
            m.setCustomName(Component.literal(golem ? "Древесный страж" : "Дух природы"));
            m.getPersistentData().putLong(UNTIL, level.getGameTime() + (long) (600 * power));
            m.getPersistentData().putUUID(OWNER, p.getUUID());
            level.addFreshEntity(m);
            near(p, level, p.position(), 16).stream().filter(e -> e instanceof net.minecraft.world.entity.monster.Enemy)
                    .findFirst().ifPresent(m::setTarget);
            vis(level, Spells.Model.RING, s.color(), 2, m.position(), Vec3.ZERO, 14);
            trail(level, s, m.position().add(0, 1, 0), 30, 0.6);
        }
    }

    private static BlockHitResult block(ServerPlayer p, Vec3 a, Vec3 b) {
        return p.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
    }
    private static Vec3 target(ServerPlayer p, Vec3 eye, Vec3 dir) {
        return block(p, eye, eye.add(dir.scale(28))).getLocation();
    }
    private static boolean valid(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
        if (e.getPersistentData().hasUUID(OWNER) && p.getUUID().equals(e.getPersistentData().getUUID(OWNER))) return false;
        if (e instanceof OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) return false;
        return !(e instanceof Player other) || (p.server.isPvpAllowed() && p.canHarmPlayer(other));
    }
    private static List<LivingEntity> near(ServerPlayer p, ServerLevel level, Vec3 c, float r) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r),
                e -> valid(p, e) && e.position().distanceTo(c) <= r + 1);
    }
    private static void area(ServerPlayer p, ServerLevel level, Spells.Spell s, float power, Vec3 c, float r) {
        for (LivingEntity e : near(p, level, c, r)) hit(p, e, s, power, c);
    }

    private static void hit(ServerPlayer p, LivingEntity e, Spells.Spell s, float power, Vec3 from) {
        float dmg = s.damage() * power;
        if (s.has("HOLY") && e.getMobType() == MobType.UNDEAD) dmg *= 1.8f;
        DamageSource src = p.damageSources().indirectMagic(p, p);
        e.invulnerableTime = 0; // чтобы все части комбинации наносили урон
        if (dmg > 0 && !e.hurt(src, dmg)) return;
        if (s.has("FIRE")) e.setSecondsOnFire((int) (4 * power));
        if (s.has("DOUSE")) e.clearFire();
        if (s.has("FROST")) e.setTicksFrozen(e.getTicksRequiredToFreeze() + (int) (100 * power));
        if (s.has("SLOW")) debuff(p, e, MobEffects.MOVEMENT_SLOWDOWN, 80, 2);
        if (s.has("STUN")) { debuff(p, e, MobEffects.MOVEMENT_SLOWDOWN, 50, 6); debuff(p, e, MobEffects.WEAKNESS, 50, 3); }
        if (s.has("POISON")) debuff(p, e, MobEffects.POISON, 120, 1);
        if (s.has("WITHER")) debuff(p, e, MobEffects.WITHER, 100, 1);
        if (s.has("WEAK")) debuff(p, e, MobEffects.WEAKNESS, 160, 1);
        if (s.has("BLIND")) debuff(p, e, MobEffects.BLINDNESS, 80, 0);
        if (s.has("GLOW")) debuff(p, e, MobEffects.GLOWING, 200, 0);
        if (s.has("PUSH")) {
            Vec3 away = e.position().subtract(from).multiply(1, 0, 1).normalize();
            push(e, away.scale(0.9).add(0, 0.3, 0));
        }
        if (s.has("LIFT")) push(e, new Vec3(0, 0.6, 0));
    }

    /** Огонь и лёд меняют мир только при mobGriefing=true и праве строить. */
    private static void blocks(ServerPlayer p, ServerLevel level, Spells.Spell s, Vec3 c, int r) {
        if (!p.mayBuild() || !level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        BlockPos center = BlockPos.containing(c);
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            if (!level.mayInteract(p, pos)) continue;
            if (s.has("DOUSE") && level.getBlockState(pos).is(Blocks.FIRE)) level.removeBlock(pos, false);
            else if (s.has("FROST") && level.getBlockState(pos).is(Blocks.WATER) && level.getFluidState(pos).isSource()) {
                level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
                level.scheduleTick(pos.immutable(), Blocks.FROSTED_ICE, 100);
            } else if (s.has("FIRE") && level.random.nextInt(6) == 0 && level.isEmptyBlock(pos)
                    && BaseFireBlock.canBePlacedAt(level, pos, p.getDirection()))
                level.setBlockAndUpdate(pos, BaseFireBlock.getState(level, pos));
        }
    }

    private static void lightning(ServerPlayer p, ServerLevel level, Vec3 at) {
        LightningBolt b = EntityType.LIGHTNING_BOLT.create(level);
        if (b == null) return;
        b.moveTo(at);
        b.setCause(p);
        b.setVisualOnly(true); // без пожаров и превращения мобов
        level.addFreshEntity(b);
    }

    static DustParticleOptions dust(int c) {
        return new DustParticleOptions(new Vector3f((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f), 1.3f);
    }
    private static void trail(ServerLevel l, Spells.Spell s, Vec3 v, int n, double spread) {
        l.sendParticles(dust(s.color()), v.x, v.y, v.z, n, spread, spread, spread, 0);
        SimpleParticleType extra = s.has("FIRE") ? ParticleTypes.FLAME : s.has("FROST") ? ParticleTypes.SNOWFLAKE
                : s.has("BOLT") ? ParticleTypes.ELECTRIC_SPARK : s.has("DOUSE") ? ParticleTypes.SPLASH
                : s.has("WITHER") ? ParticleTypes.SMOKE : s.has("HOLY") ? ParticleTypes.END_ROD : ParticleTypes.CRIT;
        l.sendParticles(extra, v.x, v.y, v.z, Math.max(1, n / 4), spread, spread, spread, 0.02);
    }
    private static void sound(ServerLevel l, Vec3 v, SoundEvent s, float pitch) {
        l.playSound(null, v.x, v.y, v.z, s, SoundSource.PLAYERS, 1f, pitch);
    }
    private static void push(Entity e, Vec3 v) {
        e.setDeltaMovement(e.getDeltaMovement().add(v));
        e.hurtMarked = true;
    }
    private static void buff(ServerPlayer p, MobEffect m, int ticks, int amp) { p.addEffect(new MobEffectInstance(m, ticks, amp)); }
    private static void debuff(ServerPlayer p, LivingEntity e, MobEffect m, int ticks, int amp) {
        e.addEffect(new MobEffectInstance(m, ticks, amp), p);
    }

    @SubscribeEvent
    public static void levelTick(TickEvent.LevelTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END || !(ev.level instanceof ServerLevel level)) return;
        for (Iterator<Temp> it = WALLS.iterator(); it.hasNext();) {
            Temp t = it.next();
            if (t.level() != level || level.getGameTime() < t.until() || !level.isLoaded(t.pos())) continue;
            if (level.getBlockState(t.pos()).is(t.block())) level.removeBlock(t.pos(), false);
            it.remove();
        }
        TASKS.addAll(PENDING);
        PENDING.clear();
        TASKS.removeIf(r -> r.level() == level
                && (r.owner().isRemoved() || !r.owner().isAlive() || r.owner().level() != level || !r.task().tick()));
    }
    @SubscribeEvent
    public static void handParticles(TickEvent.PlayerTickEvent ev) {
        if (ev.phase != TickEvent.Phase.END || !(ev.player instanceof ServerPlayer p) || p.tickCount % 5 != 0) return;
        Spells.Held h = held(p);
        if (h.isEmpty()) return;
        double yaw = Math.toRadians(p.yBodyRot);
        double side = p.getMainArm() == HumanoidArm.RIGHT ? 0.4 : -0.4;
        p.serverLevel().sendParticles(dust(h.color()), p.getX() - Math.cos(yaw) * side, p.getY() + 0.8,
                p.getZ() - Math.sin(yaw) * side, 2, 0.08, 0.08, 0.08, 0);
    }
    private static void resync(Player p) { if (p instanceof ServerPlayer sp) Net.toClient(sp, held(sp)); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) { resync(e.getEntity()); }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e) { resync(e.getEntity()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent e) { resync(e.getEntity()); }
    private static boolean isWall(Object level, BlockPos pos) {
        return WALLS.stream().anyMatch(t -> t.level() == level && t.pos().equals(pos));
    }
    /** Временные блоки нельзя добыть, чтобы стена не давала бесплатный обсидиан. */
    @SubscribeEvent public static void breakWall(BlockEvent.BreakEvent e) {
        if (isWall(e.getLevel(), e.getPos())) e.setCanceled(true);
    }
    @SubscribeEvent public static void explosion(ExplosionEvent.Detonate e) {
        e.getAffectedBlocks().removeIf(pos -> isWall(e.getLevel(), pos));
    }
    @SubscribeEvent public static void stopping(ServerStoppingEvent e) {
        for (Temp t : WALLS) if (t.level().getBlockState(t.pos()).is(t.block())) t.level().removeBlock(t.pos(), false);
        WALLS.clear();
    }
    @SubscribeEvent public static void timers(LivingEvent.LivingTickEvent e) {
        LivingEntity m = e.getEntity();
        if (m.level().isClientSide) return;
        var data = m.getPersistentData();
        if (m instanceof Mob mob && data.contains(STASIS) && m.level().getGameTime() >= data.getLong(STASIS)) {
            mob.setNoAi(false);
            data.remove(STASIS);
        }
        if (data.contains(UNTIL) && m.level().getGameTime() >= data.getLong(UNTIL)) m.discard();
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent e) {
        if (e.loadedFromDisk() && e.getEntity().getPersistentData().contains(UNTIL)) e.setCanceled(true);
    }
    @SubscribeEvent public static void drops(LivingDropsEvent e) {
        if (e.getEntity().getPersistentData().contains(UNTIL)) e.setCanceled(true);
    }
    @SubscribeEvent public static void experience(LivingExperienceDropEvent e) {
        if (e.getEntity().getPersistentData().contains(UNTIL)) e.setCanceled(true);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent e) { TASKS.clear(); PENDING.clear(); }
}
