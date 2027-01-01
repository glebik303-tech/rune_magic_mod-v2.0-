package com.runemagic;

import com.google.gson.Gson;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.loading.FMLPaths;
import org.lwjgl.glfw.GLFW;

public final class DrawScreen extends Screen {
    private static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("runemagic_gestures.json");
    private static double[][] templates;
    private Gestures.Match match = new Gestures.Match(-1, 0);
    private int matched = -1;
    private final List<Double> points = new ArrayList<>();
    private String message = "";
    private boolean book, drawing;
    private int scroll;

    DrawScreen() {
        super(Component.literal("Руны"));
        if (templates == null) templates = load();
    }

    private static double[][] copyDefaults() {
        return new double[Spells.BASE][]; // только свои знаки, стандартные знает Gestures
    }
    private static double[][] load() {
        try {
            if (Files.exists(FILE)) {
                double[][] t = new Gson().fromJson(Files.readString(FILE), double[][].class);
                if (t != null && t.length == Spells.BASE) {
                    for (int i = 0; i < t.length; i++) if (Arrays.equals(t[i], Gestures.DEFAULTS[i])) t[i] = null;
                    return t;
                }
            }
        } catch (Exception ignored) { /* повреждённый файл: берём стандартные знаки */ }
        return copyDefaults();
    }

    private double[] stroke() { return points.stream().mapToDouble(Double::doubleValue).toArray(); }

    private Gestures.Match match() {
        if (matched != points.size()) { matched = points.size(); match = Gestures.recognize(stroke(), templates); }
        return match;
    }

    private void line(GuiGraphics g, double x1, double y1, double x2, double y2, int size, int color) {
        int steps = (int) Math.max(1, Math.hypot(x2 - x1, y2 - y1));
        for (int i = 0; i <= steps; i++) {
            int x = (int) (x1 + (x2 - x1) * i / steps), y = (int) (y1 + (y2 - y1) * i / steps);
            g.fill(x, y, x + size, y + size, color);
        }
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0x90000018);
        if (book) {
            List<String> lines = Spells.recipeLines();
            int rows = Math.max(1, (height - 40) / 10);
            scroll = Math.max(0, Math.min(scroll, lines.size() - rows));
            g.drawCenteredString(font, "Книга рецептов (колесо — листать, TAB — назад)", width / 2, 10, 0xFFFFD700);
            for (int i = 0; i < rows && i + scroll < lines.size(); i++)
                g.drawCenteredString(font, lines.get(i + scroll), width / 2, 28 + i * 10, 0xFFFFFFFF);
            return;
        }
        // подсказка: 8 знаков
        int cell = Math.min(48, width / Spells.BASE);
        int left = (width - cell * Spells.BASE) / 2;
        for (int i = 0; i < Spells.BASE; i++) {
            double[] t = templates[i] != null ? templates[i] : Gestures.DEFAULTS[i];
            double s = (cell - 16) / 100.0;
            int color = 0xFF000000 | Spells.ALL.get(i).color();
            for (int k = 2; k + 1 < t.length; k += 2)
                line(g, left + i * cell + 8 + t[k-2] * s, 6 + t[k-1] * s, left + i * cell + 8 + t[k] * s, 6 + t[k+1] * s, 1, color);
            g.drawCenteredString(font, Spells.ALL.get(i).name(), left + i * cell + cell / 2, cell - 2, color);
        }
        // вторая строка: простые варианты
        for (double[] t : Gestures.ALTERNATIVES) {
            int i = (int) t[0];
            double s = (cell - 24) / 100.0, x0 = left + i * cell + 12, y0 = cell + 10;
            for (int k = 3; k + 1 < t.length; k += 2)
                line(g, x0 + t[k-2] * s, y0 + t[k-1] * s, x0 + t[k] * s, y0 + t[k+1] * s, 1, 0xFF000000 | Spells.ALL.get(i).color());
        }
        for (int k = 2; k + 1 < points.size(); k += 2)
            line(g, points.get(k-2), points.get(k-1), points.get(k), points.get(k+1), 3, 0xFF66EEFF);
        if (!ClientMod.held.isEmpty())
            g.drawCenteredString(font, "В руке: " + ClientMod.held.name(), width / 2, cell * 2 + 8, 0xFFFFFFFF);
        // распознаём после отпускания кнопки, чтобы рисование не тормозило
        int now = drawing ? -1 : match().rune();
        String status = !message.isEmpty() ? message : points.isEmpty() ? "Зажмите ЛКМ и нарисуйте знак одной линией"
                : drawing ? "Отпустите ЛКМ" : now < 0 ? "Знак не распознан" : "Распознано: " + Spells.ALL.get(now).name() + " (" + match().percent() + "%)";
        g.drawCenteredString(font, status, width / 2, height - 36, 0xFFFFFF55);
        g.drawCenteredString(font, "R — готово  ПКМ — отмена  TAB — рецепты  Shift+1..8 — свой знак  Shift+0 — сброс",
                width / 2, height - 20, 0xFFAAAAAA);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button == 1) { onClose(); return true; }
        if (button == 0 && !book) { points.clear(); matched = -1; message = ""; points.add(x); points.add(y); drawing = true; }
        return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) drawing = false;
        return true;
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && !book && points.size() >= 2 && points.size() < 4000) { points.add(x); points.add(y); }
        return true;
    }
    @Override public boolean mouseScrolled(double x, double y, double delta) {
        scroll -= (int) Math.signum(delta) * 3;
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (ClientMod.DRAW.matches(key, scan) || key == GLFW.GLFW_KEY_ENTER) {
            matched = -1;
            int rune = match().rune();
            if (points.isEmpty()) onClose();
            else if (rune >= 0) { Net.toServer(rune); onClose(); }
            else { message = "Не получилось — попробуйте ещё раз"; points.clear(); }
            return true;
        }
        if (key == GLFW.GLFW_KEY_TAB) { book = !book; return true; }
        if (hasShiftDown() && key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_8) {
            int slot = key - GLFW.GLFW_KEY_1;
            if (slot < 0) templates = copyDefaults();
            else if (Gestures.normalize(stroke()) == null) { message = "Сначала нарисуйте знак"; return true; }
            else templates[slot] = stroke();
            try {
                Files.writeString(FILE, new Gson().toJson(templates));
                message = slot < 0 ? "Стандартные знаки восстановлены" : "Новый знак: " + Spells.ALL.get(slot).name();
            } catch (Exception ex) { message = "Не удалось сохранить файл"; }
            points.clear();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void onClose() { ClientMod.keyDelay = 5; super.onClose(); }
    @Override public boolean isPauseScreen() { return false; }
}
