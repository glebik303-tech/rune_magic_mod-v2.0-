package com.runemagic;

import java.util.*;

/** Все заклинания и рецепты. Не зависит от Minecraft. */
public final class Spells {
    public enum Kind { BOLT, BEAM, NOVA, ZONE, SELF, BLINK, SKYFALL, VOLLEY, HOMING, CHAIN, WAVE, WALL, ORBIT, SUMMON, STASIS }
    public enum Model { ORB, ROCK, SHARD, SKULL, CRYSTAL, TORNADO, RING, BEAM, WINGS, HOLE, METEOR, WAVE, SHIELD, SUN }
    public record Spell(int id, String name, Kind kind, int color, float damage, float radius, Set<String> flags) {
        public boolean has(String f) { return flags.contains(f); }
        public Model model() {
            return switch (kind) {
                case HOMING -> Model.SKULL;
                case VOLLEY -> Model.SHARD;
                case BOLT -> has("EXPLODE") ? Model.METEOR : has("PUSH") && has("SLOW") ? Model.ROCK : Model.ORB;
                case ZONE -> has("PULL") && has("LIFT") ? Model.TORNADO : has("PULL") && has("WITHER") ? Model.HOLE : has("HOLY") ? Model.SUN : Model.ORB;
                case SKYFALL -> has("HOLY") ? Model.SUN : has("EXPLODE") ? Model.METEOR : Model.ORB;
                case ORBIT -> has("REFLECT") ? Model.SHIELD : Model.CRYSTAL;
                case WALL -> Model.CRYSTAL;
                default -> Model.ORB;
            };
        }
        public String about() {
            return switch (kind) {
                case BOLT -> "летящий снаряд"; case BEAM -> "мгновенный луч"; case NOVA -> "волна вокруг вас";
                case ZONE -> "область там, куда смотрите"; case SELF -> "усиление для вас"; case BLINK -> "телепорт";
                case SKYFALL -> "удары с неба"; case VOLLEY -> "залп осколков"; case HOMING -> "самонаводящиеся черепа";
                case CHAIN -> "цепь по нескольким целям"; case WAVE -> "волна вперёд"; case WALL -> "временная стена";
                case ORBIT -> "защита кружит вокруг вас"; case SUMMON -> "призыв союзников"; case STASIS -> "остановка мобов";
            };
        }
    }
    public static final List<Spell> ALL = new ArrayList<>();
    private static final Map<Integer, Integer> RECIPES = new LinkedHashMap<>();
    public static final int BASE = 8, MAX_PARTS = 4, MAX_CHARGE = 6;
    public static final int FIRE = 0, WATER = 1, EARTH = 2, AIR = 3, BOLT = 4, ICE = 5, LIGHT = 6, DARK = 7;

    private static int add(String name, Kind kind, int color, double dmg, double radius, String flags) {
        Set<String> set = flags.isEmpty() ? Set.of() : Set.of(flags.split(" "));
        ALL.add(new Spell(ALL.size(), name, kind, color, (float) dmg, (float) radius, set));
        return ALL.size() - 1;
    }
    private static int key(int a, int b) { return Math.min(a, b) * 1000 + Math.max(a, b); }
    private static int mix(int a, int b, String name, Kind kind, int color, double dmg, double radius, String flags) {
        int id = add(name, kind, color, dmg, radius, flags);
        RECIPES.put(key(a, b), id);
        return id;
    }

    static {
        add("Огонь", Kind.BOLT, 0xFF5A14, 6, 2.5, "FIRE");
        add("Вода", Kind.BOLT, 0x2F7BFF, 3, 3, "DOUSE PUSH");
        add("Земля", Kind.BOLT, 0x8B5A2B, 8, 2, "PUSH SLOW");
        add("Воздух", Kind.NOVA, 0xDDF6FF, 2, 5, "PUSH LIFT");
        add("Молния", Kind.CHAIN, 0xFFE83A, 7, 1, "BOLT");
        add("Лёд", Kind.VOLLEY, 0x9BE8FF, 5, 2.5, "FROST SLOW");
        add("Свет", Kind.BEAM, 0xFFF7B0, 5, 1, "GLOW HOLY");
        add("Тьма", Kind.HOMING, 0x4B1D6B, 6, 3, "BLIND WITHER");

        mix(FIRE, FIRE, "Инферно", Kind.BOLT, 0xFF2200, 12, 4, "FIRE EXPLODE");
        RECIPES.put(key(FIRE, WATER), AIR);
        int lava = mix(FIRE, EARTH, "Лава", Kind.ZONE, 0xFF7A00, 5, 3.5, "FIRE SLOW");
        mix(FIRE, AIR, "Огненный шторм", Kind.NOVA, 0xFF8C1A, 9, 7, "FIRE PUSH");
        mix(FIRE, BOLT, "Плазма", Kind.BEAM, 0xFF4FD8, 13, 2, "FIRE BOLT");
        mix(FIRE, ICE, "Пар", Kind.ZONE, 0xCCCCCC, 3, 4, "BLIND");
        mix(FIRE, LIGHT, "Солнечный удар", Kind.SKYFALL, 0xFFB300, 12, 2, "FIRE HOLY BLIND");
        mix(FIRE, DARK, "Адское пламя", Kind.HOMING, 0x9B0000, 10, 4, "FIRE WITHER");
        int tsunami = mix(WATER, WATER, "Цунами", Kind.WAVE, 0x1546D6, 8, 8, "DOUSE PUSH");
        int nature = mix(WATER, EARTH, "Природа", Kind.SUMMON, 0x3FBF3F, 2, 4, "POISON WOLVES");
        mix(WATER, AIR, "Ливень", Kind.ZONE, 0x6FA8FF, 2, 7, "DOUSE SLOW");
        mix(WATER, BOLT, "Шоковая волна", Kind.NOVA, 0x35E0FF, 10, 6, "STUN BOLT");
        mix(WATER, ICE, "Ледяная волна", Kind.WAVE, 0x7FD4FF, 7, 7, "FROST PUSH DOUSE");
        mix(WATER, LIGHT, "Исцеление", Kind.SELF, 0x7CFFB2, 0, 0, "HEAL REGEN DOUSE");
        mix(WATER, DARK, "Яд", Kind.ZONE, 0x6B8E23, 3, 4, "POISON WEAK");
        int quake = mix(EARTH, EARTH, "Землетрясение", Kind.NOVA, 0x6E4520, 11, 8, "LIFT SLOW");
        mix(EARTH, AIR, "Песчаная буря", Kind.ZONE, 0xD9C27A, 4, 6, "BLIND SLOW");
        mix(EARTH, BOLT, "Магнит", Kind.ZONE, 0x8899AA, 3, 7, "PULL");
        mix(EARTH, ICE, "Ледник", Kind.WALL, 0x8FB8C8, 13, 3.5, "FROST STUN");
        mix(EARTH, LIGHT, "Кристальный щит", Kind.ORBIT, 0xB9F2FF, 0, 0, "SHIELD");
        mix(EARTH, DARK, "Гравитация", Kind.ZONE, 0x3A2A55, 5, 6, "PULL SLOW");
        int vortex = mix(AIR, AIR, "Вихрь", Kind.ZONE, 0xBFE9FF, 4, 6, "PULL LIFT");
        mix(AIR, BOLT, "Гроза", Kind.SKYFALL, 0x8C8CFF, 8, 6, "BOLT");
        mix(AIR, ICE, "Метель", Kind.ZONE, 0xE8FBFF, 3, 7, "FROST SLOW");
        mix(AIR, LIGHT, "Крылья света", Kind.SELF, 0xFFFFDD, 0, 0, "FLIGHT");
        mix(AIR, DARK, "Теневой шаг", Kind.BLINK, 0x2A1A40, 6, 3, "BLIND");
        mix(BOLT, BOLT, "Гнев Зевса", Kind.SKYFALL, 0xFFFF66, 14, 5, "BOLT STUN");
        mix(BOLT, ICE, "Паралич", Kind.CHAIN, 0xAAF0FF, 7, 2, "STUN FROST");
        mix(BOLT, LIGHT, "Луч сияния", Kind.BEAM, 0xFFFFFF, 15, 1.5, "HOLY GLOW");
        mix(BOLT, DARK, "Хаос", Kind.HOMING, 0xB000FF, 9, 7, "BOLT WITHER WEAK");
        int zero = mix(ICE, ICE, "Абсолютный ноль", Kind.STASIS, 0x66CCFF, 12, 7, "FROST STUN");
        mix(ICE, LIGHT, "Зеркальный щит", Kind.ORBIT, 0xD5F5FF, 0, 0, "SHIELD REFLECT");
        mix(ICE, DARK, "Морозное проклятие", Kind.HOMING, 0x35507A, 8, 4, "FROST WEAK WITHER");
        mix(LIGHT, LIGHT, "Священное сияние", Kind.NOVA, 0xFFF0A0, 12, 9, "HOLY GLOW HEALSELF");
        mix(LIGHT, DARK, "Пустота", Kind.BEAM, 0x8040A0, 16, 2, "WEAK WITHER");
        int hole = mix(DARK, DARK, "Чёрная дыра", Kind.ZONE, 0x100018, 8, 9, "PULL WITHER");

        // Высшие: составное заклинание + базовый знак
        int meteor = mix(lava, AIR, "Метеорит", Kind.SKYFALL, 0xFF3B00, 14, 5, "FIRE EXPLODE");
        mix(vortex, FIRE, "Огненный смерч", Kind.ZONE, 0xFF6A00, 7, 7, "FIRE PULL LIFT MOVE");
        mix(hole, LIGHT, "Сверхновая", Kind.NOVA, 0xFFE0FF, 30, 12, "FIRE PUSH GLOW");
        mix(meteor, FIRE, "Армагеддон", Kind.SKYFALL, 0xC00000, 20, 10, "FIRE EXPLODE STUN");
        mix(zero, AIR, "Ледниковый период", Kind.STASIS, 0xB0E8FF, 8, 11, "FROST STUN");
        mix(nature, LIGHT, "Возрождение", Kind.SELF, 0x90FF90, 0, 0, "HEAL REGEN SHIELD");
        mix(tsunami, WATER, "Левиафан", Kind.WAVE, 0x0A2A80, 18, 12, "DOUSE PUSH LIFT");
        mix(lava, WATER, "Обсидиановая стена", Kind.WALL, 0x2A1A3A, 4, 3, "PUSH");
        mix(nature, EARTH, "Древесный страж", Kind.SUMMON, 0x5C8A3A, 0, 0, "GOLEM");
        int voidId = RECIPES.get(key(LIGHT, DARK)), storm = RECIPES.get(key(AIR, BOLT)), sunHit = RECIPES.get(key(FIRE, LIGHT));
        mix(voidId, ICE, "Остановка времени", Kind.STASIS, 0xC0A0FF, 4, 14, "GLOW");
        mix(storm, AIR, "Драконы бури", Kind.HOMING, 0x5060FF, 12, 3, "BOLT PUSH");
        mix(sunHit, LIGHT, "Малое солнце", Kind.ZONE, 0xFFD020, 9, 7, "FIRE HOLY");
        mix(quake, EARTH, "Гнев титана", Kind.SKYFALL, 0x553311, 18, 8, "PUSH SLOW EXPLODE");
    }

    /** Заклинание в руке: до 4 частей плюс заряд. Комбинируется всегда. */
    public record Held(List<Integer> parts, int charge) {
        public static final Held EMPTY = new Held(List.of(), 0);
        public boolean isEmpty() { return parts.isEmpty(); }
        public Held combine(int rune) {
            List<Integer> next = new ArrayList<>(parts);
            for (int i = 0; i < next.size(); i++) {
                Integer result = RECIPES.get(key(next.get(i), rune));
                if (result != null) { next.set(i, result); return new Held(List.copyOf(next), charge); }
            }
            if (next.size() < MAX_PARTS) { next.add(rune); return new Held(List.copyOf(next), charge); }
            return new Held(parts, Math.min(MAX_CHARGE, charge + 1));
        }
        public float power() { return 1f + 0.2f * Math.max(0, parts.size() - 1) + 0.25f * charge; }
        public int color() { return isEmpty() ? 0xFFFFFF : ALL.get(parts.get(parts.size() - 1)).color(); }
        public String name() {
            StringJoiner j = new StringJoiner(" + ");
            for (int p : parts) j.add(ALL.get(p).name());
            return charge > 0 ? j + " ★" + charge : j.toString();
        }
        public int[] encode() {
            int[] a = new int[parts.size() + 1];
            a[0] = charge;
            for (int i = 0; i < parts.size(); i++) a[i + 1] = parts.get(i);
            return a;
        }
        public static Held decode(int[] a) {
            if (a.length < 2 || a.length > MAX_PARTS + 1) return EMPTY;
            List<Integer> p = new ArrayList<>();
            for (int i = 1; i < a.length; i++) if (a[i] >= 0 && a[i] < ALL.size()) p.add(a[i]);
            return new Held(List.copyOf(p), a[0]);
        }
    }

    public static List<String> recipeLines() {
        List<String> out = new ArrayList<>();
        RECIPES.forEach((k, v) -> out.add(ALL.get(k / 1000).name() + " + " + ALL.get(k % 1000).name() + " = " + ALL.get(v).name()));
        return out;
    }
}
