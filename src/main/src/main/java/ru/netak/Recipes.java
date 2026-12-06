package ru.netak;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;

/**
 * Окно рецептов. Справа предметы, слева крафты выбранного предмета,
 * разделённые на открытые и неоткрытые. ЛКМ: как сделать, ПКМ: где нужен.
 */
public class Recipes extends Screen {
    static final Set<String> KNOWN = new HashSet<>();

    private static final int BG = 0xF4140F24, PANEL = 0xFF1E1835, CARD = 0xFF282046, SLOT = 0xFF3A3062;
    private static final int PURPLE = 0xFFB57BFF, TEAL = 0xFF5EEAD4, GOLD = 0xFFFFD76A, ORANGE = 0xFFFF8A5C, GREY = 0xFF9C93BC;
    private static final String[] FILTERS = {"all", "known", "new"};

    // запоминается между открытиями окна
    private static String query = "";
    private static int filter;
    private static Item selected;
    private static boolean uses;

    private record Hit(int x, int y, int w, int h, Runnable left, Runnable right) {}
    private final List<Hit> hits = new ArrayList<>();
    private final List<ItemStack> items = new ArrayList<>();
    private final List<Recipe<?>> open = new ArrayList<>(), closed = new ArrayList<>();
    private EditBox search;
    private boolean showClosed;
    private int itemPage, cardPage;
    private ItemStack hover = ItemStack.EMPTY;
    private int mx, my;

    Recipes() { super(Component.translatable("key.netak.recipes")); }

    private static String tr(String key, Object... args) { return Component.translatable("netak." + key, args).getString(); }

    // ---------- данные ----------

    private static boolean known(ItemStack s) { return KNOWN.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()); }

    private static String plain(String text) { return text.toLowerCase(Locale.ROOT).replace('ё', 'е').trim(); }

    private List<Recipe<?>> crafting() {
        List<Recipe<?>> list = new ArrayList<>();
        for (RecipeHolder<?> h : minecraft.level.getRecipeManager().getRecipes())
            if (h.value() instanceof ShapedRecipe || h.value() instanceof ShapelessRecipe) list.add(h.value());
        return list;
    }

    private ItemStack result(Recipe<?> r) { return r.getResultItem(minecraft.level.registryAccess()); }

    /** Крафт открыт, когда вы держали в руках все его ингредиенты. */
    private static boolean opened(Recipe<?> r) {
        for (Ingredient i : r.getIngredients()) {
            if (i.isEmpty()) continue;
            if (Arrays.stream(i.getItems()).noneMatch(Recipes::known)) return false;
        }
        return true;
    }

    private void filterItems() {
        items.clear();
        Set<Item> useful = new HashSet<>();
        for (Recipe<?> r : crafting()) useful.add(result(r).getItem());
        String q = plain(query);
        Map<ItemStack, Integer> rank = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack stack = new ItemStack(item);
            if (stack.isEmpty()) continue;
            boolean have = known(stack);
            if (!have && !useful.contains(item)) continue;
            if (filter == 1 && !have || filter == 2 && have) continue;
            String name = plain(stack.getHoverName().getString());
            String text = name + " " + BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', ' ');
            if (!Arrays.stream(q.split(" +")).allMatch(text::contains)) continue;
            int match = name.equals(q) ? 0 : name.startsWith(q) ? 1 : name.contains(q) ? 2 : 3;
            rank.put(stack, q.isEmpty() ? (have ? 0 : 1) : match);
            items.add(stack);
        }
        items.sort(Comparator.<ItemStack>comparingInt(rank::get).thenComparing(i -> i.getHoverName().getString()));
    }

    private void findRecipes() {
        open.clear();
        closed.clear();
        cardPage = 0;
        if (selected == null) return;
        ItemStack stack = new ItemStack(selected);
        for (Recipe<?> r : crafting()) {
            boolean fits = uses ? r.getIngredients().stream().anyMatch(i -> i.test(stack)) : result(r).is(selected);
            if (fits) (opened(r) ? open : closed).add(r);
        }
        showClosed = open.isEmpty() && !closed.isEmpty();
    }

    private void select(Item item, boolean asIngredient) {
        selected = item;
        uses = asIngredient;
        findRecipes();
    }

    // ---------- размеры окна ----------

    private int winX() { return Math.max(4, (width - 620) / 2); }
    private int winY() { return Math.max(4, (height - 360) / 2); }
    private int winW() { return width - winX() * 2; }
    private int winH() { return height - winY() * 2; }
    private int sideW() { return Math.max(110, winW() * 34 / 100); }
    private int sideX() { return winX() + winW() - sideW() - 6; }

    @Override
    protected void init() {
        search = new EditBox(font, sideX() + 18, winY() + 29, sideW() - 34, 12, Component.translatable("netak.search"));
        search.setBordered(false);
        search.setValue(query);
        search.setResponder(text -> { query = text; itemPage = 0; filterItems(); });
        addWidget(search);  // рисуется вручную, поверх панелей
        setInitialFocus(search);
        filterItems();
        findRecipes();
    }

    // ---------- рисование ----------

    private static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 2, y, x + w - 2, y + 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
        g.fill(x, y + 2, x + w, y + h - 2, color);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
        g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
    }

    private boolean over(int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    private void tab(GuiGraphics g, String text, int x, int y, int w, boolean active, int accent, Runnable action) {
        round(g, x, y, w, 15, active ? accent : over(x, y, w, 15) ? SLOT : CARD);
        String label = font.plainSubstrByWidth(text, w - 4);
        g.drawString(font, label, x + (w - font.width(label)) / 2, y + 4, active ? 0xFF140F24 : 0xFFE9E4F7, false);
        hits.add(new Hit(x, y, w, 15, action, action));
    }

    /** Ячейка предмета. stack == null: ингредиент ещё не открыт. */
    private void slot(GuiGraphics g, ItemStack stack, int x, int y) {
        boolean hovered = over(x, y, 17, 17);
        round(g, x, y, 17, 17, hovered ? PURPLE : SLOT);
        if (stack == null) {
            g.drawString(font, "?", x + 6, y + 5, ORANGE, true);
            return;
        }
        if (stack.isEmpty()) return;
        g.renderItem(stack, x, y);
        g.renderItemDecorations(font, stack, x, y);
        if (hovered) hover = stack;
        Item item = stack.getItem();
        hits.add(new Hit(x, y, 17, 17, () -> select(item, false), () -> select(item, true)));
    }

    private void card(GuiGraphics g, Recipe<?> r, int x, int y, int w, int h) {
        boolean full = opened(r);
        int accent = full ? TEAL : ORANGE;
        round(g, x, y, w, h, accent);
        round(g, x + 1, y + 1, w - 2, h - 2, CARD);
        g.fillGradient(x + 2, y + 2, x + w - 2, y + 14, (accent & 0x00FFFFFF) | 0x38000000, 0x00000000);

        int bx = x + (w - 98) / 2, by = y + (h - 54) / 2;
        int columns = r instanceof ShapedRecipe s ? s.getWidth() : 3;
        ItemStack[] grid = new ItemStack[9];
        Arrays.fill(grid, ItemStack.EMPTY);
        var list = r.getIngredients();
        for (int i = 0; i < list.size(); i++) {
            ItemStack[] options = list.get(i).getItems();
            int at = (i / columns) * 3 + i % columns;
            if (options.length == 0 || at > 8) continue;
            grid[at] = Arrays.stream(options).filter(Recipes::known).findFirst().orElse(null);
        }
        for (int n = 0; n < 9; n++) slot(g, grid[n], bx + n % 3 * 18, by + n / 3 * 18);
        g.drawString(font, "➜", bx + 61, by + 23, accent, true);
        ItemStack out = result(r);
        slot(g, full || known(out) ? out : null, bx + 78, by + 18);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        mx = mouseX;
        my = mouseY;
        hits.clear();
        hover = ItemStack.EMPTY;
        int x = winX(), y = winY(), w = winW(), h = winH();

        // окно и шапка
        round(g, x + 3, y + 4, w, h, 0x60000000);
        round(g, x, y, w, h, PURPLE);
        round(g, x + 1, y + 1, w - 2, h - 2, BG);
        g.fillGradient(x + 2, y + 2, x + w - 2, y + 22, 0x906B3FC0, 0x00000000);
        g.drawString(font, tr("netak.r.title"), x + 10, y + 8, GOLD, true);
        String count = tr("netak.r.count", KNOWN.size());
        g.drawString(font, count, x + w - 10 - font.width(count), y + 8, TEAL, false);

        side(g, y, h);
        main(g, x + 6, y + 23, sideX() - x - 12, h - 29);
        if (!hover.isEmpty()) g.renderTooltip(font, hover, mouseX, mouseY);
    }

    /** Правая панель: поиск, фильтр и все предметы. */
    private void side(GuiGraphics g, int y, int h) {
        int x = sideX(), w = sideW();
        round(g, x, y + 23, w, h - 29, PANEL);
        round(g, x + 4, y + 26, w - 8, 15, SLOT);
        g.drawString(font, "⌕", x + 8, y + 29, PURPLE, false);
        if (query.isEmpty()) g.drawString(font, tr("netak.r.search"), x + 19, y + 29, GREY, false);
        search.render(g, mx, my, 0);
        if (!query.isEmpty()) {
            g.drawString(font, "✕", x + w - 14, y + 29, ORANGE, false);
            hits.add(new Hit(x + w - 18, y + 26, 14, 15, () -> search.setValue(""), () -> search.setValue("")));
        }
        int tw = (w - 12) / 3;
        for (int i = 0; i < 3; i++) {
            int n = i;
            tab(g, tr("filter." + FILTERS[i]), x + 4 + i * (tw + 2), y + 45, tw, filter == i, PURPLE, () -> { filter = n; itemPage = 0; filterItems(); });
        }

        int columns = Math.max(1, (w - 8) / 18), rows = Math.max(1, (h - 90) / 18);
        int left = x + (w - columns * 18) / 2, top = y + 64;
        int perPage = columns * rows, pages = Math.max(1, (items.size() + perPage - 1) / perPage);
        itemPage = Math.max(0, Math.min(itemPage, pages - 1));
        for (int n = 0; n < perPage; n++) {
            int sx = left + n % columns * 18, sy = top + n / columns * 18;
            int index = itemPage * perPage + n;
            if (index >= items.size()) { round(g, sx, sy, 17, 17, 0xFF251E40); continue; }
            ItemStack stack = items.get(index);
            slot(g, stack, sx, sy);
            if (stack.getItem() == selected) g.renderOutline(sx - 1, sy - 1, 19, 19, GOLD);
            if (!known(stack)) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.fill(sx, sy, sx + 17, sy + 17, 0x99140F24);
                g.drawString(font, "?", sx + 11, sy + 9, ORANGE, true);
                g.pose().popPose();
            }
        }
        pager(g, x + 4, y + h - 23, w - 8, itemPage, pages, step -> itemPage += step);
    }

    private void pager(GuiGraphics g, int x, int y, int w, int page, int pages, java.util.function.IntConsumer move) {
        tab(g, "◀", x, y, 22, false, PURPLE, () -> move.accept(-1));
        tab(g, "▶", x + w - 22, y, 22, false, PURPLE, () -> move.accept(1));
        g.drawCenteredString(font, (page + 1) + " / " + pages, x + w / 2, y + 4, GREY);
    }

    /** Левая часть: выбранный предмет и его крафты. */
    private void main(GuiGraphics g, int x, int y, int w, int h) {
        round(g, x, y, w, h, PANEL);
        if (selected == null) {
            int cy = y + h / 2 - 40;
            for (int i = 0; i < 3; i++) {
                int sx = x + w / 2 - 28 + i * 20;
                round(g, sx, cy, 17, 17, SLOT);
                g.drawString(font, "?", sx + 6, cy + 5, ORANGE, true);
            }
            g.drawCenteredString(font, tr("netak.r.pick"), x + w / 2, cy + 28, 0xFFFFFFFF);
            g.drawCenteredString(font, tr("netak.r.lmb"), x + w / 2, cy + 44, TEAL);
            g.drawCenteredString(font, tr("netak.r.rmb"), x + w / 2, cy + 56, GOLD);
            return;
        }
        ItemStack stack = new ItemStack(selected);
        round(g, x + 4, y + 4, 28, 28, GOLD);
        round(g, x + 5, y + 5, 26, 26, SLOT);
        g.pose().pushPose();
        g.pose().translate(x + 6, y + 6, 0);
        g.pose().scale(1.5f, 1.5f, 1f);
        g.renderItem(stack, 0, 0);
        g.pose().popPose();
        g.drawString(font, font.plainSubstrByWidth(stack.getHoverName().getString(), w - 42), x + 38, y + 8, 0xFFFFFFFF, true);
        g.drawString(font, tr(known(stack) ? "r.had" : "r.never"), x + 38, y + 20, known(stack) ? TEAL : ORANGE, false);

        int half = (w - 10) / 2;
        tab(g, tr("netak.r.make"), x + 4, y + 36, half, !uses, GOLD, () -> select(selected, false));
        tab(g, tr("netak.r.uses"), x + 6 + half, y + 36, half, uses, GOLD, () -> select(selected, true));
        tab(g, tr("netak.r.open", open.size()), x + 4, y + 54, half, !showClosed, TEAL, () -> { showClosed = false; cardPage = 0; });
        tab(g, tr("netak.r.closed", closed.size()), x + 6 + half, y + 54, half, showClosed, ORANGE, () -> { showClosed = true; cardPage = 0; });

        List<Recipe<?>> list = showClosed ? closed : open;
        int top = y + 73, areaW = w - 8, areaH = h - 73 - 22;
        int columns = Math.max(1, areaW / 108), rows = Math.max(1, areaH / 64);
        int cw = (areaW - (columns - 1) * 4) / columns, ch = Math.min(90, (areaH - (rows - 1) * 4) / rows);
        int perPage = columns * rows, pages = Math.max(1, (list.size() + perPage - 1) / perPage);
        cardPage = Math.max(0, Math.min(cardPage, pages - 1));
        if (list.isEmpty())
            g.drawCenteredString(font, tr(showClosed ? "r.alldone" : "r.none"), x + w / 2, top + areaH / 2 - 4, GREY);
        for (int n = 0; n < perPage && cardPage * perPage + n < list.size(); n++)
            card(g, list.get(cardPage * perPage + n), x + 4 + n % columns * (cw + 4), top + n / columns * (ch + 4), cw, ch);
        pager(g, x + 4, y + h - 18, w - 8, cardPage, pages, step -> cardPage += step);
    }

    // ---------- управление ----------

    @Override
    public boolean mouseClicked(double clickX, double clickY, int button) {
        if (button <= 1)
            for (Hit hit : List.copyOf(hits))
                if (clickX >= hit.x() && clickX < hit.x() + hit.w() && clickY >= hit.y() && clickY < hit.y() + hit.h()) {
                    (button == 1 ? hit.right() : hit.left()).run();
                    return true;
                }
        return super.mouseClicked(clickX, clickY, button);
    }

    @Override
    public boolean mouseScrolled(double scrollX, double scrollY, double dx, double dy) {
        int step = dy > 0 ? -1 : 1;
        if (scrollX >= sideX()) itemPage += step;
        else cardPage += step;
        return true;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
