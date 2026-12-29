package dev.engine_room.flywheel.api.skin;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * Screen-owned, keyboard accessible list. Reuse a bounded number of row widgets and keep filtered
 * indices separate from the authoritative ordering in the host. No model or texture is retained.
 */
public final class AppearanceList {
	private final Font font;
	private final EditBox search;
	private final Button previous, next;
	private final Button[] rows;
	private final int x, y, width, height;
	private final List<Integer> matches = new ArrayList<>();
	private List<String> labels = List.of();
	private int selected = -1, top;

	public AppearanceList(Font font, int x, int y, int width, int height, Component hint,
			Consumer<AbstractWidget> add, IntConsumer pick) {
		this.font = font;
		this.x = x;
		this.y = y;
		this.width = width;
		this.height = height;
		search = new EditBox(font, x, y, width, 18, hint);
		search.setHint(hint);
		search.setMaxLength(80);
		add.accept(search);
		rows = new Button[Math.max(1, (height - 44) / 21)];
		for (int i = 0; i < rows.length; i++) {
			int row = i;
			rows[i] = Button.builder(Component.empty(), b -> {
				if (top + row < matches.size()) pick.accept(matches.get(top + row));
			}).bounds(x, y + 22 + 21 * i, width, 20).build();
			add.accept(rows[i]);
		}
		previous = Button.builder(Component.literal("<"), b -> page(-rows.length))
				.bounds(x, y + height - 18, 21, 18).build();
		next = Button.builder(Component.literal(">"), b -> page(rows.length))
				.bounds(x + width - 21, y + height - 18, 21, 18).build();
		add.accept(previous);
		add.accept(next);
		search.setResponder(query -> filter());
		filter();
	}

	/** Each change of source clears any text or tooltip belonging to the old scope. */
	public void entries(List<String> labels, int selected) {
		this.labels = List.copyOf(labels);
		this.selected = selected;
		if (!search.getValue().isEmpty()) search.setValue("");
		filter();
	}

	public void selected(int index) {
		if (selected == index) return;
		selected = index;
		page(0);
	}

	private void filter() {
		String needle = search.getValue().strip().toLowerCase(Locale.ROOT);
		matches.clear();
		for (int i = 0; i < labels.size(); i++) {
			if (needle.isEmpty() || labels.get(i).toLowerCase(Locale.ROOT).contains(needle)) matches.add(i);
		}
		top = Math.max(0, matches.indexOf(selected) / rows.length * rows.length);
		page(0);
	}

	private void page(int move) {
		top = Math.clamp(top + move, 0, Math.max(0, matches.size() - rows.length));
		previous.active = top > 0;
		next.active = top + rows.length < matches.size();
		for (int i = 0; i < rows.length; i++) {
			var row = rows[i];
			row.visible = row.active = i + top < matches.size();
			row.setTooltip(null);
			if (!row.visible) {
				row.setMessage(Component.empty());
				continue;
			}
			int index = matches.get(i + top);
			String name = labels.get(index);
			String text = clip(font, name, width - 14);
			if (!name.equals(text)) row.setTooltip(Tooltip.create(Component.literal(name)));
			row.setMessage(Component.literal(text).withStyle(index == selected ? ChatFormatting.GOLD : ChatFormatting.WHITE));
		}
	}

	public static String clip(Font font, String text, int width) {
		if (font.width(text) <= width) return text;
		return font.plainSubstrByWidth(text, Math.max(1, width - font.width("…"))) + "…";
	}

	public boolean scroll(double mouseX, double mouseY, double amount) {
		if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height || amount == 0) return false;
		page(amount < 0 ? 1 : -1);
		return true;
	}

	public void draw(GuiGraphicsExtractor gui) {
		int end = Math.min(top + rows.length, matches.size());
		String count = matches.isEmpty() ? "0" : (top + 1) + "–" + end + "/" + matches.size();
		if (font.width(count) > width - 44) count = Integer.toString(matches.size());
		gui.centeredText(font, count, x + width / 2, y + height - 13, 0xffc0cbd8);
	}
}
