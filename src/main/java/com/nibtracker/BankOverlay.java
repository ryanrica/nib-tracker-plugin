package com.nibtracker;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.WidgetItemOverlay;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;

/**
 * A farm run's things in the bank and the seed vault. What's still to take is filled in gold with how many; what the player has
 * with them is ticked; what they don't own is red. Headings say which ones go in the rune pouch and which are only reminders.
 * It only draws. What to draw is worked out once a tick.
 */
@Singleton
class BankOverlay extends WidgetItemOverlay
{
	private static final Color TAKE = RouteClickOverlay.GOLD, NONE = Look.BAD;
	/* How strongly an item is filled, of 255: enough to stand out, and still see what it is. */
	private static final int FILL = 125;
	private static final Stroke TICK = new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND), TICK_EDGE = new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	/* Where the website's tab has the pouch's runes, and the first row that can hold the reminders. */
	private static final int[] POUCH = {40, 41, 42, 48, 49, 50};
	/* Its row for the runes that don't fit in the pouch. */
	private static final int LOOSE = 56;
	private static final int ROW = 8, REMINDERS = 64;
	private static final String IN_POUCH = "In your rune pouch", IN_BAG = "In your bag, as the pouch is full", IF_NEEDED = "Only if you need them";
	/* Between one bank square and the next. */
	private static final int ACROSS = 48, DOWN = 36;

	/** What's drawn over one square. */
	@RequiredArgsConstructor
	static final class Mark
	{
		/* What the square held when it was looked at: the bank may have moved on since. */
		final int item;
		final String text;
		final BufferedImage picture;
		final boolean ticked;
		/* A heading for the squares from this one on, and where it starts from this one's corner. */
		String heading;
		int headX, headY;
	}

	private final Client client;
	private final ItemManager itemManager;
	private final ItemVersions versions;
	private List<RunBag.Row> rows = Collections.emptyList();
	/* Every version that does for each thing to bring. */
	private final Map<Integer, RunBag.Row> byItem = new HashMap<>();
	private final Map<String, BufferedImage> pictures = new HashMap<>();
	Map<Widget, Mark> marks = Collections.emptyMap();

	@Inject
	BankOverlay(Client client, ItemManager itemManager, ItemVersions versions)
	{
		this.client = client;
		this.itemManager = itemManager;
		this.versions = versions;
		showOnBank();
		showOnInterfaces(InterfaceID.SEED_VAULT);
	}

	/** Finds what to mark until the next tick. Client thread. */
	void look(List<RunBag.Row> bring)
	{
		if (!bring.equals(rows))
		{
			rows = bring;
			byItem.clear();
			pictures.clear();
			bring.forEach(r -> versions(r.item).forEach(v -> byItem.putIfAbsent(v, r)));
			bring.forEach(r -> byItem.put(r.item, r));
		}
		if (bring.isEmpty())
		{
			marks = Collections.emptyMap();
			return;
		}
		Map<Widget, Mark> out = new HashMap<>();
		Map<RunBag.Row, List<Widget>> bank = squares(InterfaceID.Bankmain.ITEMS);
		bank.forEach((r, at) -> mark(out, r, at));
		if (heading(out, bank, RunBag.Kind.RUNE))
		{
			bank.values().stream().map(at -> at.get(0)).filter(w -> w.getIndex() == LOOSE).findFirst().ifPresent(w -> say(out, w, IN_BAG, 0, -5));
		}
		heading(out, bank, RunBag.Kind.REMINDER);
		squares(InterfaceID.SeedVault.OBJ_LIST).forEach((r, at) -> {
			if (r.fetch > 0)
			{
				out.put(at.get(0), take(at.get(0), r.fetch));
			}
		});
		marks = out;
	}

	/* Where each thing is: the very item, and only without it the first other version. */
	private Map<RunBag.Row, List<Widget>> squares(int list)
	{
		Widget in = client.getWidget(list);
		Widget[] all = in == null || in.isHidden() ? null : in.getDynamicChildren();
		Map<RunBag.Row, List<Widget>> out = new LinkedHashMap<>();
		for (Widget w : all == null ? new Widget[0] : all)
		{
			int item = w == null || w.getItemId() <= 0 || w.isSelfHidden() ? 0 : real(w.getItemId());
			RunBag.Row r = byItem.get(item);
			if (r != null)
			{
				List<Widget> at = out.computeIfAbsent(r, x -> new ArrayList<>());
				boolean first = at.isEmpty() || real(at.get(0).getItemId()) == item, better = !first && item == r.item;
				if (better)
				{
					at.clear();
				}
				if (first || better)
				{
					at.add(w);
				}
			}
		}
		return out;
	}

	private void mark(Map<Widget, Mark> out, RunBag.Row r, List<Widget> at)
	{
		if (r.kind == RunBag.Kind.REMINDER)
		{
			return;
		}
		if (at.size() > 1 && at.size() == r.count)
		{
			// A square each, as in the bag.
			int have = r.count - r.take - r.fetch - r.lost;
			for (int i = 0; i < at.size(); i++)
			{
				Widget w = at.get(i);
				RunBag.Where where = i >= have + r.take + r.fetch ? RunBag.Where.NOWHERE : i >= have + r.take ? RunBag.Where.VAULT : i >= have ? RunBag.Where.BANK : r.where == RunBag.Where.LEPRECHAUN ? r.where : RunBag.Where.WITH_YOU;
				put(out, w, where, 1, "None");
			}
			return;
		}
		put(out, at.get(0), r.where, r.take, r.lost < r.count ? r.lost + " short" : "None");
	}

	private void put(Map<Widget, Mark> out, Widget w, RunBag.Where where, int take, String none)
	{
		switch (where)
		{
			case WITH_YOU:
				out.put(w, new Mark(w.getItemId(), "", null, true));
				break;
			case BANK:
				out.put(w, take(w, take));
				break;
			case VAULT:
			case MAYBE_VAULT:
				out.put(w, new Mark(w.getItemId(), "Vault", null, false));
				break;
			case NOWHERE:
				out.put(w, new Mark(w.getItemId(), none, filled(w, NONE), false));
				break;
			default:
				break;
		}
	}

	private Mark take(Widget w, int n)
	{
		return new Mark(w.getItemId(), n > 1 ? "Take " + n : "Take", filled(w, TAKE), false);
	}

	/* Only in the website's own tab, where these things have a place of their own. */
	private boolean heading(Map<Widget, Mark> out, Map<RunBag.Row, List<Widget>> bank, RunBag.Kind kind)
	{
		List<Widget> at = rows.stream().filter(r -> r.kind == kind).map(r -> bank.getOrDefault(r, Collections.emptyList()).stream().findFirst().orElse(null)).collect(Collectors.toList());
		if (at.isEmpty() || at.contains(null))
		{
			return false;
		}
		boolean runes = kind == RunBag.Kind.RUNE;
		int first = at.get(0).getIndex();
		if (runes ? at.size() > POUCH.length || !IntStream.range(0, at.size()).allMatch(i -> at.get(i).getIndex() == POUCH[i])
			: first < REMINDERS || first % ROW != 0 || !IntStream.range(0, at.size()).allMatch(i -> at.get(i).getIndex() == first + i))
		{
			return false;
		}
		// Under the runes, beside a fourth; and over the reminders, where a row is free.
		say(out, at.get(0), runes ? IN_POUCH : IF_NEEDED, runes ? Math.max(0, at.size() - 3) * ACROSS : 0, runes ? DOWN + 12 : -6);
		return true;
	}

	private static void say(Map<Widget, Mark> out, Widget at, String heading, int x, int y)
	{
		Mark m = out.computeIfAbsent(at, w -> new Mark(w.getItemId(), "", null, false));
		m.heading = heading;
		m.headX = x;
		m.headY = y;
	}

	/* The item's own shape in a colour, with its edge. */
	private BufferedImage filled(Widget w, Color colour)
	{
		int n = w.getItemQuantity(), many = n <= 0 || n == Integer.MAX_VALUE ? 1 : n;
		return pictures.computeIfAbsent(real(w.getItemId()) + " " + many + " " + colour.getRGB(), k -> {
			AsyncBufferedImage item = sprite(real(w.getItemId()), many);
			BufferedImage out = new BufferedImage(item.getWidth(), item.getHeight(), BufferedImage.TYPE_INT_ARGB);
			item.onLoaded(() -> {
				Graphics2D g = out.createGraphics();
				g.drawImage(ImageUtil.fillImage(item, new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), FILL)), 0, 0, null);
				g.drawImage(edge(real(w.getItemId()), many, colour), 0, 0, null);
				g.dispose();
			});
			return out;
		});
	}

	AsyncBufferedImage sprite(int item, int many)
	{
		return itemManager.getImage(item, many, false);
	}

	BufferedImage edge(int item, int many, Color colour)
	{
		return itemManager.getItemOutline(item, many, colour);
	}

	/* The item itself for a placeholder. */
	int real(int item)
	{
		return itemManager.canonicalize(item);
	}

	Collection<Integer> versions(int item)
	{
		return versions.of(item);
	}

	@Override
	public void renderItemOverlay(Graphics2D g, int itemId, WidgetItem at)
	{
		Mark m = marks.get(at.getWidget());
		if (m == null || m.item != itemId)
		{
			return;
		}
		Rectangle r = at.getCanvasBounds();
		if (m.picture != null)
		{
			g.drawImage(m.picture, r.x, r.y, null);
		}
		if (m.ticked)
		{
			tick(g, r);
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		if (!m.text.isEmpty())
		{
			FontMetrics f = g.getFontMetrics();
			say(g, m.text, r.x + (r.width - f.stringWidth(m.text)) / 2, r.y + r.height);
		}
		if (m.heading != null)
		{
			say(g, m.heading, r.x + m.headX, r.y + m.headY);
		}
	}

	private static void say(Graphics2D g, String text, int x, int y)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, y + 1);
		g.drawString(text, x + 1, y);
		g.drawString(text, x - 1, y);
		g.drawString(text, x, y - 1);
		g.setColor(Look.FG);
		g.drawString(text, x, y);
	}

	private static void tick(Graphics2D g, Rectangle r)
	{
		Object was = g.getRenderingHint(RenderingHints.KEY_ANTIALIASING);
		Stroke line = g.getStroke();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int x = r.x + r.width - 14, y = r.y + r.height - 8;
		g.setStroke(TICK_EDGE);
		g.setColor(Color.BLACK);
		g.drawLine(x, y, x + 4, y + 4);
		g.drawLine(x + 4, y + 4, x + 11, y - 5);
		g.setStroke(TICK);
		g.setColor(Look.GOOD);
		g.drawLine(x, y, x + 4, y + 4);
		g.drawLine(x + 4, y + 4, x + 11, y - 5);
		g.setStroke(line);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, was);
	}
}
