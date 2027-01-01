package com.runemagic;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Net {
    public static final int CAST = -1, CANCEL = -2;
    /** action: 0..7 — нарисованный знак, CAST или CANCEL */
    public record Action(int action) {}
    public record Sync(int[] held) {}
    private static final SimpleChannel CH = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RuneMagic.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    static void register() {
        CH.registerMessage(0, Action.class, (m, b) -> b.writeInt(m.action()), b -> new Action(b.readInt()), (m, c) -> {
            c.get().enqueueWork(() -> {
                ServerPlayer p = c.get().getSender();
                if (p != null) SpellEngine.handle(p, m.action());
            });
            c.get().setPacketHandled(true);
        });
        CH.registerMessage(1, Sync.class, (m, b) -> b.writeVarIntArray(m.held()), Net::readSync, (m, c) -> {
            c.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientMod.sync(m.held())));
            c.get().setPacketHandled(true);
        });
    }
    private static Sync readSync(FriendlyByteBuf b) { return new Sync(b.readVarIntArray(8)); }
    public static void toServer(int action) { CH.sendToServer(new Action(action)); }
    public static void toClient(ServerPlayer p, Spells.Held held) {
        CH.send(PacketDistributor.PLAYER.with(() -> p), new Sync(held.encode()));
    }
}
