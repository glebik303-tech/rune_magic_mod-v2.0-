package com.runemagic;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

public final class ClientMod {
    public static final KeyMapping DRAW = new KeyMapping("key.runemagic.draw",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.runemagic");
    static Spells.Held held = Spells.Held.EMPTY;
    static int keyDelay;
    private static boolean waitRelease;

    static void sync(int[] data) { held = Spells.Held.decode(data); }

    @Mod.EventBusSubscriber(modid = RuneMagic.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e) { e.register(DRAW); }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(RuneMagic.VISUAL.get(), Meshes::new);
        }
        @SubscribeEvent public static void overlay(RegisterGuiOverlaysEvent e) {
            e.registerAboveAll("spell_hud", (gui, g, partial, w, h) -> {
                Minecraft mc = Minecraft.getInstance();
                if (held.isEmpty() || mc.options.hideGui || mc.screen != null) return;
                g.drawCenteredString(mc.font, held.name() + " — " + Spells.ALL.get(held.parts().get(held.parts().size() - 1)).about(), w / 2, h - 72, 0xFF000000 | held.color());
                g.drawCenteredString(mc.font, "ЛКМ — применить   ПКМ — отменить   R — добавить знак", w / 2, h - 60, 0xFFAAAAAA);
            });
        }
    }

    @Mod.EventBusSubscriber(modid = RuneMagic.ID, value = Dist.CLIENT)
    public static final class Game {
        @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) { held = Spells.Held.EMPTY; return; }
            if (keyDelay > 0) keyDelay--;
            if (!mc.options.keyAttack.isDown() && !mc.options.keyUse.isDown()) waitRelease = false;
            while (DRAW.consumeClick())
                if (keyDelay == 0 && mc.screen == null && !mc.player.isSpectator()) mc.setScreen(new DrawScreen());
        }

        @SubscribeEvent public static void click(InputEvent.InteractionKeyMappingTriggered e) {
            boolean mine = !held.isEmpty() && (e.isAttack() || e.isUseItem());
            if ((!mine && !waitRelease) || e.isPickBlock()) return;
            e.setCanceled(true);
            e.setSwingHand(false);
            if (waitRelease) return;
            waitRelease = true; // один клик = одно действие
            Net.toServer(e.isAttack() ? Net.CAST : Net.CANCEL);
            held = Spells.Held.EMPTY;
        }

        @SubscribeEvent public static void hand(RenderHandEvent e) {
            Minecraft mc = Minecraft.getInstance();
            if (held.isEmpty() || mc.player == null) return;
            e.setCanceled(true); // сфера заменяет руку и предмет
            if (e.getHand() != InteractionHand.MAIN_HAND) return;
            float time = mc.player.tickCount + e.getPartialTick();
            float side = mc.player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
            PoseStack pose = e.getPoseStack();
            pose.pushPose();
            pose.translate(0.45f * side, -0.3f + Math.sin(time * 0.12f) * 0.02f, -0.8f);
            int n = held.parts().size();
            // у каждой части комбинации своя маленькая 3D-модель, они кружат в руке
            for (int i = 0; i < n; i++) {
                Spells.Spell s = Spells.ALL.get(held.parts().get(i));
                double a = time * 0.1 + i * Math.PI * 2 / n;
                pose.pushPose();
                if (n > 1) pose.translate(Math.cos(a) * 0.1, Math.sin(a) * 0.1, 0);
                float scale = (n > 1 ? 0.12f : 0.2f) + 0.008f * held.charge();
                pose.scale(scale, scale, scale);
                Spells.Model m = s.model();
                if (m == Spells.Model.TORNADO || m == Spells.Model.HOLE || m == Spells.Model.SUN) m = Spells.Model.ORB;
                Meshes.draw(m, s.color(), 1, time, new Vector3f(0, 1, 0), pose, e.getMultiBufferSource());
                pose.popPose();
            }
            pose.popPose();
        }
    }
}
