package ru.netak;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import org.lwjgl.glfw.GLFW;

public class NetakClient implements ClientModInitializer {
    private record Entry(String key, int fx, String who) {}
    private static final List<Entry> BOOK = new ArrayList<>();  // новые сверху
    private static long toastUntil;
    private static Entry toast;

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Book.TYPE, (payload, context) -> receive(payload));
        ClientPlayNetworking.registerGlobalReceiver(Known.TYPE, (payload, context) -> {
            Recipes.KNOWN.clear();
            Recipes.KNOWN.addAll(Arrays.asList(payload.items().split("\n")));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { BOOK.clear(); Recipes.KNOWN.clear(); toast = null; });
        KeyMapping recipes = KeyBindingHelper.registerKeyBinding(new KeyMapping("Рецепты", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, "Всё не то"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { while (recipes.consumeClick()) mc.setScreen(new Recipes()); });
        KeyMapping key = KeyBindingHelper.registerKeyBinding(new KeyMapping("Книга открытий", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, "Всё не то"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> { while (key.consumeClick()) mc.setScreen(new BookScreen()); });
        HudRenderCallback.EVENT.register((g, delta) -> hud(g));
    }

    private static void receive(Book book) {
        BOOK.clear();
        for (String line : book.lines().split("\n")) {
            String[] p = line.split("\t");
            if (p.length != 3) continue;
            int fx = Integer.parseInt(p[1]);
            if (fx >= 0 && fx < Effects.ALL.size()) BOOK.add(0, new Entry(p[0], fx, p[2]));
        }
        if (book.fresh() && !BOOK.isEmpty()) {
            toast = BOOK.get(0);
            toastUntil = System.currentTimeMillis() + 5000;
        }
    }

    private static ResourceLocation idOf(String key) { return ResourceLocation.parse(key.substring(2)); }

    private static Component subject(String key) {
        ResourceLocation id = idOf(key);
        if (key.startsWith("b:")) return BuiltInRegistries.BLOCK.get(id).getName();
        if (key.startsWith("m:")) return BuiltInRegistries.ENTITY_TYPE.get(id).getDescription();
        return new ItemStack(BuiltInRegistries.ITEM.get(id)).getHoverName();
    }

    private static ItemStack icon(String key) {
        ResourceLocation id = idOf(key);
        if (key.startsWith("m:")) {
            SpawnEggItem egg = SpawnEggItem.byId(BuiltInRegistries.ENTITY_TYPE.get(id));
            return new ItemStack(egg != null ? egg : Items.SKELETON_SKULL);
        }
        ItemStack stack = new ItemStack(key.startsWith("b:") ? BuiltInRegistries.BLOCK.get(id).asItem() : BuiltInRegistries.ITEM.get(id));
        return stack.isEmpty() ? new ItemStack(Items.PAPER) : stack;
    }

    /** Подставляет названия на языке игрока вместо @item:, @mob:, @block: */
    private static String describe(int fx) {
        String text = Effects.ALL.get(fx).text();
        int at = text.indexOf('@');
        if (at < 0) return text;
        String[] p = text.substring(at + 1).split(":");
        String kind = p[0].equals("item") ? "c:" : p[0].equals("mob") ? "m:" : "b:";
        return text.substring(0, at) + subject(kind + "minecraft:" + p[1]).getString();
    }

    private static String verb(String key) {
        return key.startsWith("b:") ? "Сломано" : key.startsWith("m:") ? "Побеждён" : "Скрафчено";
    }

    private static long found() { return BOOK.stream().map(Entry::fx).distinct().count(); }

    private static String rank(long n) {
        return n < 10 ? "Простак" : n < 30 ? "Любопытный" : n < 70 ? "Исследователь" : n < 150 ? "Учёный" : "Знаток всего не того";
    }

    private static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    private static void panel(GuiGraphics g, int x, int y, int w, int h, int accent) {
        round(g, x + 2, y + 3, w, h, 0x50000000);
        round(g, x, y, w, h, accent);
        round(g, x + 1, y + 1, w - 2, h - 2, 0xF2161127);
        g.fillGradient(x + 2, y + 2, x + w - 2, y + Math.min(20, h - 2), (accent & 0x00FFFFFF) | 0x50000000, 0x00000000);
    }

    private static void progress(GuiGraphics g, int x, int y, int w) {
        round(g, x, y, w, 7, 0xFF342B52);
        int fill = (int) ((w - 2) * found() / Math.max(1, Effects.ALL.size()));
        if (fill > 0) g.fillGradient(x + 1, y + 1, x + 1 + fill, y + 6, 0xFF5EEAD4, 0xFF4F8CFF);
    }

    private static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null) return;
        Font font = mc.font;
        panel(g, 8, 8, 140, 50, 0xFFB57BFF);
        g.drawString(font, "✦ ВСЁ НЕ ТО", 16, 15, 0xFFD9B8FF, true);
        g.drawString(font, found() + " / " + Effects.ALL.size(), 16, 28, 0xFFFFD76A, false);
        g.drawString(font, "[J] книга", 140 - font.width("[J] книга"), 28, 0xFF8F86AD, false);
        progress(g, 16, 42, 124);

        long left = toastUntil - System.currentTimeMillis();
        if (toast == null || left <= 0) return;
        float slide = Math.min(1f, Math.min(left, 5000 - left) / 300f);
        int w = Math.min(240, g.guiWidth() - 20);
        var lines = font.split(Component.literal(describe(toast.fx())), w - 44);
        int h = 36 + lines.size() * 10;
        int x = g.guiWidth() - w - 8;
        int y = (int) (-h - 4 + (h + 12) * Math.max(0, slide));
        int color = Effects.ALL.get(toast.fx()).color();
        panel(g, x, y, w, h, color);
        g.renderItem(icon(toast.key()), x + 10, y + (h - 16) / 2);
        g.drawString(font, "НОВОЕ ОТКРЫТИЕ!", x + 34, y + 8, color, true);
        g.drawString(font, font.plainSubstrByWidth(verb(toast.key()) + ": " + subject(toast.key()).getString(), w - 44), x + 34, y + 20, 0xFFFFFFFF, false);
        int ty = y + 30;
        for (var line : lines) { g.drawString(font, line, x + 34, ty, 0xFFB9B0D6, false); ty += 10; }
    }

    private static class BookScreen extends Screen {
        private static final String[] TABS = {"Всё", "Блоки", "Мобы", "Крафт"};
        private static final String[] PREFIX = {"", "b:", "m:", "c:"};
        private int tab, scroll;

        BookScreen() { super(Component.literal("Книга открытий")); }

        @Override
        protected void init() {
            for (int i = 0; i < TABS.length; i++) {
                int n = i;
                addRenderableWidget(Button.builder(Component.literal(TABS[i]), b -> { tab = n; scroll = 0; })
                    .bounds(width / 2 - 183 + i * 74, height - 26, 70, 20).build());
            }
            addRenderableWidget(Button.builder(Component.literal("Рецепты"), b -> minecraft.setScreen(new Recipes()))
                .bounds(width / 2 - 183 + 4 * 74, height - 26, 70, 20).build());
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double dx, double dy) {
            scroll = Math.max(0, scroll - (int) (dy * 24));
            return true;
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
            super.render(g, mouseX, mouseY, delta);
            int w = Math.min(420, width - 16), x = (width - w) / 2, bottom = height - 32;
            panel(g, x, 6, w, bottom - 6, 0xFFB57BFF);
            g.drawCenteredString(font, "✦ КНИГА ОТКРЫТИЙ · " + TABS[tab] + " ✦", width / 2, 13, 0xFFFFD76A);
            g.drawCenteredString(font, "Звание: " + rank(found()) + " · эффектов " + found() + " из " + Effects.ALL.size(), width / 2, 26, 0xFFB9B0D6);
            progress(g, x + 12, 38, w - 24);

            int top = 50, columns = w >= 340 ? 2 : 1, cw = (w - 16 - (columns - 1) * 4) / columns, ch = 46;
            List<Entry> list = BOOK.stream().filter(e -> e.key().startsWith(PREFIX[tab])).toList();
            int rows = (list.size() + columns - 1) / columns;
            scroll = Math.min(scroll, Math.max(0, rows * (ch + 4) - (bottom - 4 - top)));
            g.enableScissor(x + 4, top, x + w - 4, bottom - 4);
            if (list.isEmpty()) g.drawCenteredString(font, "Пока пусто. Ломайте, крафтите, сражайтесь!", width / 2, top + 20, 0xFF8F86AD);
            for (int i = 0; i < list.size(); i++) {
                Entry e = list.get(i);
                int cx = x + 8 + (i % columns) * (cw + 4), cy = top + (i / columns) * (ch + 4) - scroll;
                if (cy + ch < top || cy > bottom) continue;
                int color = Effects.ALL.get(e.fx()).color();
                round(g, cx, cy, cw, ch, 0xFF2A2244);
                g.fill(cx, cy + 3, cx + 2, cy + ch - 3, color);
                g.renderItem(icon(e.key()), cx + 7, cy + 6);
                g.drawString(font, font.plainSubstrByWidth(subject(e.key()).getString(), cw - 34), cx + 28, cy + 5, 0xFFFFFFFF, false);
                g.drawString(font, font.plainSubstrByWidth("нашёл " + e.who(), cw - 34), cx + 28, cy + 15, 0xFF8F86AD, false);
                var lines = font.split(Component.literal(describe(e.fx())), cw - 14);
                for (int n = 0; n < Math.min(2, lines.size()); n++) g.drawString(font, lines.get(n), cx + 8, cy + 26 + n * 10, color, false);
            }
            g.disableScissor();
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }
}
