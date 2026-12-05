package ru.netak;

import java.util.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;

/** Рецепты как в JEI: ЛКМ по предмету: как сделать, ПКМ: где используется. */
public class Recipes extends Screen {
    static final Set<String> KNOWN = new HashSet<>();
    private static String query = "";
    private final List<ItemStack> items = new ArrayList<>();
    private final List<Recipe<?>> shown = new ArrayList<>();
    private ItemStack selected = ItemStack.EMPTY;
    private boolean uses;
    private int itemPage, recipePage;
    private ItemStack hover = ItemStack.EMPTY;

    Recipes() { super(Component.literal("Рецепты")); }

    private static boolean known(ItemStack s) { return KNOWN.contains(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()); }

    private int listX() { return width / 2 + 6; }
    private int columns() { return Math.max(1, (width - listX() - 8) / 18); }
    private int rows() { return Math.max(1, (height - 76) / 18); }

    /** Список открытых предметов с учётом поиска. */
    private void filter() {
        items.clear();
        String q = query.toLowerCase(Locale.ROOT);
        for (String id : KNOWN) {
            if (id.isEmpty()) continue;
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
            ItemStack stack = new ItemStack(item);
            if (!stack.isEmpty() && stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)) items.add(stack);
        }
        items.sort(Comparator.comparing((ItemStack s) -> s.getHoverName().getString()));
    }

    private void select(ItemStack stack, boolean asIngredient) {
        selected = stack.copy();
        uses = asIngredient;
        recipePage = 0;
        shown.clear();
        for (RecipeHolder<?> h : minecraft.level.getRecipeManager().getRecipes()) {
            Recipe<?> r = h.value();
            if (!(r instanceof ShapedRecipe) && !(r instanceof ShapelessRecipe)) continue;
            if (asIngredient) {
                for (Ingredient i : r.getIngredients())
                    if (i.test(stack)) { shown.add(r); break; }
            } else if (r.getResultItem(minecraft.level.registryAccess()).is(stack.getItem())) {
                shown.add(r);
            }
        }
    }

    private void button(String label, int x, int y, int w, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        EditBox search = new EditBox(font, listX(), 24, Math.max(60, width - listX() - 10), 18, Component.literal("Поиск"));
        search.setValue(query);
        search.setResponder(text -> { query = text; itemPage = 0; filter(); });
        addRenderableWidget(search);

        button("◀", listX(), height - 26, 24, () -> itemPage--);
        button("▶", width - 34, height - 26, 24, () -> itemPage++);
        int center = width / 4;
        button("◀", center - 70, height - 26, 24, () -> recipePage--);
        button("▶", center + 46, height - 26, 24, () -> recipePage++);
        button("Как сделать", center - 82, 44, 80, () -> { if (!selected.isEmpty()) select(selected, false); });
        button("Где нужен", center + 2, 44, 80, () -> { if (!selected.isEmpty()) select(selected, true); });
        filter();
    }

    /** Ячейка с предметом. stack == null: ещё не открыто. */
    private void slot(GuiGraphics g, ItemStack stack, int x, int y, int mouseX, int mouseY) {
        boolean over = mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18;
        g.fill(x, y, x + 17, y + 17, over ? 0xFF6A4FA8 : 0xFF342B52);
        if (stack == null) {
            g.drawString(font, "?", x + 6, y + 5, 0xFFFF8A5C, false);
        } else if (!stack.isEmpty()) {
            g.renderItem(stack, x, y);
            if (stack.getCount() > 1) g.drawString(font, "x" + stack.getCount(), x + 20, y + 5, 0xFFFFFFFF, false);
            if (over) hover = stack;
        }
    }

    /** Предмет в каждой ячейке сетки 3x3 выбранного рецепта. */
    private ItemStack[] grid(Recipe<?> r) {
        ItemStack[] grid = new ItemStack[9];
        Arrays.fill(grid, ItemStack.EMPTY);
        int w = r instanceof ShapedRecipe s ? s.getWidth() : 3;
        var list = r.getIngredients();
        for (int i = 0; i < list.size(); i++) {
            ItemStack[] options = list.get(i).getItems();
            int at = (i / w) * 3 + i % w;
            if (options.length == 0 || at > 8) continue;
            grid[at] = null;
            for (ItemStack o : options) if (known(o)) { grid[at] = o; break; }
        }
        return grid;
    }

    private static int gridY(int n) { return 90 + n / 3 * 18; }
    private int gridX(int n) { return width / 4 - 64 + n % 3 * 18; }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        hover = ItemStack.EMPTY;
        g.drawCenteredString(font, "✦ РЕЦЕПТЫ ✦", width / 2, 8, 0xFFFFD76A);

        // справа: все открытые предметы
        int perPage = columns() * rows();
        int pages = Math.max(1, (items.size() + perPage - 1) / perPage);
        itemPage = Math.max(0, Math.min(itemPage, pages - 1));
        for (int n = 0; n < perPage && itemPage * perPage + n < items.size(); n++)
            slot(g, items.get(itemPage * perPage + n), listX() + n % columns() * 18, 48 + n / columns() * 18, mouseX, mouseY);
        g.drawCenteredString(font, (itemPage + 1) + "/" + pages, (listX() + width - 10) / 2, height - 20, 0xFFB9B0D6);

        // слева: рецепт выбранного предмета
        int center = width / 4;
        if (selected.isEmpty()) {
            g.drawCenteredString(font, "Нажми на предмет справа", center, 96, 0xFFFFFFFF);
            g.drawCenteredString(font, "ЛКМ: как сделать", center, 112, 0xFFB9B0D6);
            g.drawCenteredString(font, "ПКМ: где нужен", center, 124, 0xFFB9B0D6);
        } else {
            g.drawCenteredString(font, font.plainSubstrByWidth(selected.getHoverName().getString(), width / 2 - 12), center, 72, 0xFF5EEAD4);
            if (shown.isEmpty()) {
                g.drawCenteredString(font, "Рецептов нет", center, 100, 0xFFB9B0D6);
            } else {
                recipePage = Math.max(0, Math.min(recipePage, shown.size() - 1));
                Recipe<?> r = shown.get(recipePage);
                ItemStack[] grid = grid(r);
                boolean full = true;
                for (int n = 0; n < 9; n++) {
                    slot(g, grid[n], gridX(n), gridY(n), mouseX, mouseY);
                    if (grid[n] == null) full = false;
                }
                g.drawString(font, "➜", center - 2, 113, 0xFFB57BFF, false);
                // результат виден, если вы уже держали его или знаете все ингредиенты
                ItemStack result = r.getResultItem(minecraft.level.registryAccess());
                slot(g, full || known(result) ? result : null, center + 16, 108, mouseX, mouseY);
                g.drawCenteredString(font, (recipePage + 1) + "/" + shown.size(), center, height - 20, 0xFFB9B0D6);
            }
        }
        if (!hover.isEmpty()) g.renderTooltip(font, hover, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (button > 1) return false;
        // клик по списку справа
        int column = (int) Math.floor((mx - listX()) / 18), row = (int) Math.floor((my - 48) / 18);
        if (column >= 0 && column < columns() && row >= 0 && row < rows()) {
            int index = itemPage * columns() * rows() + row * columns() + column;
            if (index < items.size()) { select(items.get(index), button == 1); return true; }
        }
        // клик по ингредиенту или результату открывает уже его рецепт
        if (selected.isEmpty() || shown.isEmpty()) return false;
        Recipe<?> r = shown.get(recipePage);
        ItemStack[] grid = grid(r);
        for (int n = 0; n < 9; n++)
            if (grid[n] != null && !grid[n].isEmpty() && mx >= gridX(n) && mx < gridX(n) + 18 && my >= gridY(n) && my < gridY(n) + 18) {
                select(grid[n], button == 1);
                return true;
            }
        ItemStack result = r.getResultItem(minecraft.level.registryAccess());
        if (known(result) && mx >= width / 4 + 16 && mx < width / 4 + 34 && my >= 108 && my < 126) {
            select(result, button == 1);
            return true;
        }
        return false;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
