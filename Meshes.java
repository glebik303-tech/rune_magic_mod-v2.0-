package com.runemagic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Все 3D-модели строятся кодом из граней. */
public final class Meshes extends EntityRenderer<SpellVisual> {
    private static final ResourceLocation WHITE = new ResourceLocation(RuneMagic.ID, "textures/entity/white.png");

    public Meshes(EntityRendererProvider.Context ctx) { super(ctx); }
    @Override public ResourceLocation getTextureLocation(SpellVisual e) { return WHITE; }

    @Override public void render(SpellVisual e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        draw(e.model(), e.color(), e.scale(), e.tickCount + partial, e.dir(), pose, buffers);
        pose.popPose();
    }

    static void draw(Spells.Model model, int color, float scale, float t, Vector3f dir, PoseStack p, MultiBufferSource buffers) {
        VertexConsumer v = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        Vector3f d = new Vector3f(dir);
        if (d.lengthSquared() < 1e-4f) d.set(0, 1, 0);
        float length = d.length();
        d.normalize();
        float heading = (float) Math.atan2(d.x, d.z);
        int bright = mix(color, 0xFFFFFF, 0.6f), dark = mix(color, 0x000000, 0.5f);
        switch (model) {
            case ORB -> {
                p.scale(scale, scale, scale);
                spin(p, t * 8, t * 5);
                sphere(v, p, 0.25f, bright, 255);
                sphere(v, p, 0.42f, color, 90);
            }
            case ROCK -> {
                p.scale(scale, scale, scale);
                spin(p, t * 14, t * 9);
                box(v, p, 0, 0, 0, .3f, .25f, .28f, color, 255);
                box(v, p, .2f, .15f, .1f, .18f, .18f, .18f, dark, 255);
                box(v, p, -.18f, -.12f, -.15f, .2f, .16f, .18f, mix(color, 0xFFFFFF, .2f), 255);
            }
            case METEOR -> {
                p.scale(scale, scale, scale);
                p.pushPose();
                spin(p, t * 11, t * 17);
                box(v, p, 0, 0, 0, .45f, .45f, .45f, 0x3A2018, 255);
                box(v, p, 0, 0, 0, .58f, .18f, .18f, color, 255);
                box(v, p, 0, 0, 0, .18f, .58f, .18f, color, 255);
                box(v, p, 0, 0, 0, .18f, .18f, .58f, color, 255);
                p.popPose();
                sphere(v, p, 0.8f, color, 70);
            }
            case SHARD -> {
                p.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d));
                p.scale(scale, scale, scale);
                p.mulPose(Axis.YP.rotationDegrees(t * 25));
                octa(v, p, .14f, .6f, color, 220);
                octa(v, p, .06f, .45f, bright, 255);
            }
            case CRYSTAL -> {
                p.scale(scale, scale, scale);
                p.mulPose(Axis.YP.rotationDegrees(t * 6));
                octa(v, p, .25f, .45f, color, 190);
                octa(v, p, .1f, .2f, bright, 255);
            }
            case SKULL -> {
                p.mulPose(Axis.YP.rotation(heading));
                p.scale(scale, scale, scale);
                box(v, p, 0, .05f, 0, .25f, .22f, .22f, mix(color, 0xFFFFFF, .45f), 255);
                box(v, p, 0, -.22f, .05f, .16f, .07f, .16f, color, 255);
                box(v, p, -.1f, .06f, .22f, .06f, .06f, .02f, 0x100008, 255);
                box(v, p, .1f, .06f, .22f, .06f, .06f, .02f, 0x100008, 255);
                sphere(v, p, 0.45f, color, 50);
            }
            case TORNADO -> {
                for (int i = 0; i < 10; i++) {
                    p.pushPose();
                    p.translate(Math.sin(t * .2f + i * .7f) * .15f * i / 3, i * .4f * scale, Math.cos(t * .2f + i * .7f) * .15f * i / 3);
                    p.mulPose(Axis.YP.rotationDegrees(t * (30 - i) + i * 40));
                    ring(v, p, (.3f + i * .18f) * scale, .25f, .25f, i % 2 == 0 ? color : bright, 130, 10);
                    p.popPose();
                }
            }
            case RING -> {
                float r = Math.max(.1f, Math.min(1, t / 10f) * scale);
                int alpha = (int) Math.max(20, 230 - t * 15);
                p.translate(0, .15f, 0);
                ring(v, p, r, .5f, .5f, color, alpha, 32);
                ring(v, p, r * .75f, .25f, .25f, bright, alpha, 32);
            }
            case BEAM -> {
                p.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), d));
                float w = scale * Math.max(.1f, 1 - t / 11f);
                p.mulPose(Axis.YP.rotationDegrees(t * 40));
                box(v, p, 0, length / 2, 0, .05f * w, length / 2, .05f * w, bright, 255);
                box(v, p, 0, length / 2, 0, .14f * w, length / 2, .14f * w, color, 100);
            }
            case WINGS -> {
                p.mulPose(Axis.YP.rotation(heading));
                p.translate(0, 0, -.25f);
                for (int side = -1; side <= 1; side += 2) {
                    p.pushPose();
                    p.mulPose(Axis.YP.rotationDegrees(side * (20 + (float) Math.sin(t * .3f) * 25)));
                    for (int i = 0; i < 6; i++)
                        box(v, p, side * (.2f + i * .22f), .15f + i * .08f - i * i * .012f, 0, .12f, .45f - i * .04f, .02f,
                                i % 2 == 0 ? color : bright, 210);
                    p.popPose();
                }
            }
            case HOLE -> {
                p.translate(0, 1.5f, 0);
                sphere(v, p, .7f * scale, 0x050008, 255);
                for (int i = 0; i < 3; i++) {
                    p.pushPose();
                    spin(p, i * 60 + t * 2, t * (9 + i * 4));
                    ring(v, p, (1.2f + i * .35f) * scale, .25f, .05f, i == 1 ? 0xC050FF : 0x501880, 190, 28);
                    p.popPose();
                }
            }
            case WAVE -> {
                p.mulPose(Axis.YP.rotation(heading));
                int half = (int) Math.ceil(scale);
                for (int i = -half * 2; i <= half * 2; i++) {
                    float h = 1.1f + (float) Math.sin(t * .5f + i * .8f) * .35f;
                    box(v, p, i * .5f, h / 2, 0, .26f, h / 2, .3f, color, 150);
                    box(v, p, i * .5f, h, .25f, .26f, .14f, .25f, bright, 210);
                }
            }
            case SHIELD -> {
                p.mulPose(Axis.YP.rotation(heading));
                p.scale(scale, scale, scale);
                box(v, p, 0, 0, 0, .35f, .55f, .03f, color, 120);
                box(v, p, 0, .55f, 0, .38f, .04f, .05f, bright, 255);
                box(v, p, 0, -.55f, 0, .38f, .04f, .05f, bright, 255);
                octa(v, p, .12f, .2f, bright, 255);
            }
            case SUN -> {
                p.translate(0, .5f, 0);
                p.scale(scale, scale, scale);
                sphere(v, p, .6f, bright, 255);
                sphere(v, p, .85f, color, 100);
                for (int i = 0; i < 8; i++) {
                    p.pushPose();
                    p.mulPose(Axis.YP.rotationDegrees(t * 3));
                    p.mulPose(Axis.ZP.rotationDegrees(i * 45 + t * 2));
                    box(v, p, 0, 1.2f, 0, .06f, .3f, .06f, color, 200);
                    p.popPose();
                }
            }
        }
    }

    private static void spin(PoseStack p, float x, float y) {
        p.mulPose(Axis.YP.rotationDegrees(y));
        p.mulPose(Axis.XP.rotationDegrees(x));
    }
    private static int mix(int a, int b, float f) {
        int out = 0;
        for (int s = 0; s <= 16; s += 8) out |= (int) ((a >> s & 255) * (1 - f) + (b >> s & 255) * f) << s;
        return out;
    }
    private static void quad(VertexConsumer v, PoseStack p, int color, int alpha, Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a));
        if (n.lengthSquared() < 1e-10f) n.set(c).sub(a).cross(new Vector3f(d).sub(a));
        n.normalize();
        for (Vector3f q : new Vector3f[]{a, b, c, d})
            v.vertex(p.last().pose(), q.x, q.y, q.z).color(color >> 16 & 255, color >> 8 & 255, color & 255, alpha)
                    .uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0)
                    .normal(p.last().normal(), n.x, n.y, n.z).endVertex();
    }
    private static Vector3f at(double x, double y, double z) { return new Vector3f((float) x, (float) y, (float) z); }

    private static void box(VertexConsumer v, PoseStack p, float x, float y, float z, float w, float h, float d, int c, int a) {
        Vector3f[] q = new Vector3f[8];
        for (int i = 0; i < 8; i++) q[i] = at(x + ((i & 1) == 0 ? -w : w), y + ((i & 2) == 0 ? -h : h), z + ((i & 4) == 0 ? -d : d));
        int[][] faces = {{0,2,3,1}, {4,5,7,6}, {0,4,6,2}, {1,3,7,5}, {2,6,7,3}, {0,1,5,4}};
        for (int[] f : faces) quad(v, p, c, a, q[f[0]], q[f[1]], q[f[2]], q[f[3]]);
    }
    private static Vector3f point(float r, int lat, int lon) {
        double a = Math.PI * lat / 6 - Math.PI / 2, b = Math.PI * lon / 5;
        return at(r * Math.cos(a) * Math.cos(b), r * Math.sin(a), r * Math.cos(a) * Math.sin(b));
    }
    private static void sphere(VertexConsumer v, PoseStack p, float r, int c, int a) {
        for (int i = 0; i < 6; i++)
            for (int j = 0; j < 10; j++)
                quad(v, p, c, a, point(r, i, j), point(r, i + 1, j), point(r, i + 1, j + 1), point(r, i, j + 1));
    }
    private static void octa(VertexConsumer v, PoseStack p, float w, float h, int c, int a) {
        Vector3f[] m = {at(w, 0, 0), at(0, 0, w), at(-w, 0, 0), at(0, 0, -w)};
        for (int i = 0; i < 4; i++) {
            Vector3f x = m[i], y = m[(i + 1) % 4], top = at(0, h, 0), low = at(0, -h, 0);
            quad(v, p, c, a, x, top, y, y);
            quad(v, p, c, a, y, low, x, x);
        }
    }
    private static void ring(VertexConsumer v, PoseStack p, float r, float width, float height, int c, int a, int n) {
        for (int i = 0; i < n; i++) {
            double x = Math.PI * 2 * i / n, y = Math.PI * 2 * (i + 1) / n;
            float in = Math.max(0, r - width);
            quad(v, p, c, a, at(Math.cos(x) * r, 0, Math.sin(x) * r), at(Math.cos(y) * r, 0, Math.sin(y) * r),
                    at(Math.cos(y) * in, height, Math.sin(y) * in), at(Math.cos(x) * in, height, Math.sin(x) * in));
        }
    }
}
