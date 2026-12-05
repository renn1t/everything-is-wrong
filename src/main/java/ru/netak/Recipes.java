package ru.netak;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;

/** Книга рецептов: открывается по частям, по мере того как вы находите предметы. */
public class Recipes extends Screen {
    static final Set<String> KNOWN = new HashSet<>();
    private record Card(ItemStack[] grid, ItemStack result, boolean full, int seen) {}
    private final List<Card> cards = new ArrayList<>();
    private boolean onlyFull;
    private int page, perPage = 1;

    Recipes() { super(Component.literal("Рецепты")); }

    private static boolean known(ItemStack s) { return KNOWN.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()); }

    private void build() {
        cards.clear();
        for (RecipeHolder<?> h : minecraft.level.getRecipeManager().getRecipes()) {
            Recipe<?> r = h.value();
            if (!(r instanceof ShapedRecipe) && !(r instanceof ShapelessRecipe)) continue;
            ItemStack[] grid = new ItemStack[9];
            Arrays.fill(grid, ItemStack.EMPTY);
            int width = r instanceof ShapedRecipe s ? s.getWidth() : 3;
            int seen = 0;
            boolean full = true;
            var list = r.getIngredients();
            for (int i = 0; i < list.size() && i < 9; i++) {
                ItemStack[] options = list.get(i).getItems();
                if (options.length == 0) continue;
                ItemStack pick = null;
                for (ItemStack o : options) if (known(o)) { pick = o; break; }
                int slot = (i / width) * 3 + i % width;
                if (slot > 8) continue;
                if (pick != null) seen++; else full = false;
                grid[slot] = pick != null ? pick : null;  // null = ещё неизвестно
            }
            if (seen > 0) cards.add(new Card(grid, r.getResultItem(minecraft.level.registryAccess()), full, seen));
        }
        if (onlyFull) cards.removeIf(c -> !c.full());
        cards.sort(Comparator.<Card, Boolean>comparing(c -> !c.full()).thenComparing(c -> -c.seen()));
    }

    @Override
    protected void init() {
        build();
        int y = height - 26, x = width / 2;
        addRenderableWidget(Button.builder(Component.literal("◀"), b -> page--).bounds(x - 112, y, 30, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Только открытые / все"), b -> { onlyFull = !onlyFull; page = 0; build(); })
            .bounds(x - 78, y, 156, 20).build());
        addRenderableWidget(Button.builder(Component.literal("▶"), b -> page++).bounds(x + 82, y, 30, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        int cw = 118, ch = 62;
        int columns = Math.max(1, (width - 20) / (cw + 6)), rows = Math.max(1, (height - 62) / (ch + 6));
        perPage = columns * rows;
        int pages = Math.max(1, (cards.size() + perPage - 1) / perPage);
        page = Math.max(0, Math.min(page, pages - 1));
        g.drawCenteredString(font, "✦ РЕЦЕПТЫ: " + cards.size() + " · страница " + (page + 1) + "/" + pages + " ✦", width / 2, 10, 0xFFFFD76A);
        if (cards.isEmpty()) g.drawCenteredString(font, "Подбирайте предметы, и здесь появятся части крафтов", width / 2, 40, 0xFFB9B0D6);

        int left = (width - columns * (cw + 6) + 6) / 2;
        ItemStack hover = ItemStack.EMPTY;
        for (int n = 0; n < perPage && page * perPage + n < cards.size(); n++) {
            Card c = cards.get(page * perPage + n);
            int x = left + (n % columns) * (cw + 6), y = 24 + (n / columns) * (ch + 6);
            g.fill(x, y, x + cw, y + ch, c.full() ? 0xFF5EEAD4 : 0xFF6A5A9A);
            g.fill(x + 1, y + 1, x + cw - 1, y + ch - 1, 0xF2161127);
            for (int i = 0; i < 9; i++) {
                int sx = x + 4 + (i % 3) * 18, sy = y + 4 + (i / 3) * 18;
                g.fill(sx, sy, sx + 17, sy + 17, 0xFF342B52);
                ItemStack s = c.grid()[i];
                if (s == null) g.drawString(font, "?", sx + 6, sy + 5, 0xFFFF8A5C, false);
                else if (!s.isEmpty()) {
                    g.renderItem(s, sx, sy);
                    if (mouseX >= sx && mouseX < sx + 17 && mouseY >= sy && mouseY < sy + 17) hover = s;
                }
            }
            g.drawString(font, "➜", x + 66, y + 27, 0xFFB57BFF, false);
            int rx = x + 88, ry = y + 22;
            g.fill(rx - 2, ry - 2, rx + 18, ry + 18, 0xFF342B52);
            if (c.full()) {
                g.renderItem(c.result(), rx, ry);
                if (c.result().getCount() > 1) g.drawString(font, "x" + c.result().getCount(), rx, ry + 22, 0xFFFFFFFF, false);
                if (mouseX >= rx && mouseX < rx + 17 && mouseY >= ry && mouseY < ry + 17) hover = c.result();
            } else g.drawString(font, "?", rx + 6, ry + 5, 0xFFFFD76A, false);
        }
        if (!hover.isEmpty()) g.renderTooltip(font, hover, mouseX, mouseY);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
