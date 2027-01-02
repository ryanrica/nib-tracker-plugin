package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.awt.AlphaComposite;
import java.awt.Component;
import java.awt.Composite;
import java.awt.CompositeContext;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.runelite.client.ui.overlay.Overlay;
import org.junit.Test;

/** What made the plugin slow before stays fixed as boxes, pages and fields are added. */
public class SpeedTest
{
	private static final String NEVER = " Never raise a limit or add an exception to get a change through.";
	private static final String KEEP = "The game asks for a box about 50 times a second. Work out what it shows when that changes, draw it with "
		+ "Drawn.show(g, draw, everything it depends on), and add the box to boxes() in SpeedTest." + NEVER;

	/* Boxes that can't be kept as a picture, and why. */
	private static final Map<String, String> MOVING = Map.of("RouteClickOverlay", "outlines people and objects, which move every frame; it looks for them once a tick",
		"RouteScreenOverlay", "only a few plain rectangles, over the game's own tabs and menus wherever they are; it looks for them once a tick",
		"BankOverlay", "a kept picture on each item to take, which moves as the bank is scrolled; it works them out once a tick");

	private static final String SLOW_IN_A_FRAME = "\\.stream\\(|new (Font|Color|BufferedImage|ArrayList|HashMap)\\b|resizeImage\\(|getScaledInstance\\("
		+ "|getImage\\(|String\\.format\\(|Pattern\\.|\\.replace\\w*\\(|\\.split\\(|\\.search\\(|getItemComposition\\(";

	/* What each file may use, counted: every one of these goes through a long list. */
	private static final Object[][] LONG_LISTS = {
		{"\\w*(?:[iI]temManager|\\bitems)\\.search\\(", Map.of("GoalTracker.java", 1, "GoalsPanel.java", 1),
			"ItemManager.search goes through every item in the game. Use an id (gameval's ItemID, or the one the website sent), or keep the answer in a map as GoalTracker.itemIds does."},
		{"getScene\\(\\)|\\.npcs\\(\\)|\\.players\\(\\)|getNpcs\\(\\)|getPlayers\\(\\)|getTiles\\(\\)", Map.of("RouteClickOverlay.java", 5),
			"This looks through the map or everyone on it. Follow NpcSpawned, GameObjectSpawned and their despawns and keep your own short list."},
	};

	/* Events that come many times a tick, and why each one that listens is quick. */
	private static final String OFTEN = "ClientTick|BeforeRender|BeforeMenuRender|ScriptPreFired|ScriptPostFired|ScriptCallbackEvent|MenuEntryAdded|PostMenuSort|WidgetLoaded|ClientLoopTick|PostClientTick|SoundEffectPlayed|AreaSoundEffectPlayed|AnimationChanged|GraphicChanged|InteractingChanged|ProjectileMoved";
	private static final Map<String, String> QUICK = Map.of(
		"SentSetup.java ScriptPreFired", "e.getScriptId() == ScriptID.",
		"CollectionLogTracker.java ScriptPostFired", "e.getScriptId() != ScriptID.");

	private static Map<String, String> sources() throws IOException
	{
		Map<String, String> out = new TreeMap<>();
		try (Stream<Path> s = Files.walk(Paths.get("src/main/java")))
		{
			for (Path p : s.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList()))
			{
				out.put(p.getFileName().toString(), new String(Files.readAllBytes(p), StandardCharsets.UTF_8)
					.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", ""));
			}
		}
		return out;
	}

	private static Set<String> named(String regex) throws IOException
	{
		Set<String> out = new TreeSet<>();
		for (String src : sources().values())
		{
			Matcher m = Pattern.compile("class (\\w+)(?:<[^>]*>)?\\s+extends " + regex).matcher(src);
			while (m.find())
			{
				out.add(m.group(1));
			}
		}
		return out;
	}

	private static String body(String src, int from)
	{
		int at = src.indexOf('{', from), depth = 0, i = at;
		do
		{
			depth += src.charAt(i) == '{' ? 1 : src.charAt(i) == '}' ? -1 : 0;
			i++;
		}
		while (depth > 0);
		return src.substring(at, i);
	}

	/** A box to draw, how to tell it the same thing again, and how to change what it shows. */
	private static final class Case
	{
		final Overlay box;
		final Runnable again;
		final Runnable change;

		Case(Overlay box, Runnable again, Runnable change)
		{
			this.box = box;
			this.again = again;
			this.change = change;
		}
	}

	private static Map<String, Case> boxes(NibTrackerConfig.OverlayStyle style)
	{
		NibTrackerConfig config = new NibTrackerConfig()
		{
			@Override
			public OverlayStyle overlayStyle()
			{
				return style;
			}
		};
		Map<String, Case> out = new LinkedHashMap<>();
		GoalOverlay goals = new GoalOverlay(null, null, null, config);
		goals.set(entries("73/80"));
		out.put("GoalOverlay", new Case(goals, () -> { }, () -> goals.set(entries("74/80"))));
		RouteOverlay route = new RouteOverlay(null, config, null);
		route.show(steps(1), "120 tiles", lines(), "Then the bank");
		out.put("RouteOverlay", new Case(route, () -> route.show(steps(1), "120 tiles", lines(), "Then the bank"),
			() -> route.show(steps(2), "90 tiles", lines(), "Then the bank")));
		return out;
	}

	private static List<GoalOverlay.Entry> entries(String value)
	{
		List<GoalOverlay.Entry> out = new ArrayList<>();
		for (int i = 0; i < 12; i++)
		{
			out.add(new GoalOverlay.Entry("★ Farming favourites", GoalsPanel.LOGO, "Goal " + i, value, "", .9, false, ""));
		}
		return out;
	}

	private static RouteProgress steps(int done)
	{
		return new RouteProgress(null, "The windmill", "Climb the ladder", done, 3);
	}

	private static List<RouteSteps.Line> lines()
	{
		return Arrays.asList(new RouteSteps.Line("1. Teleport to Varrock", true, false), new RouteSteps.Line("2. Climb the ladder", false, true));
	}

	/** Draws one frame, and counts what was put on the screen: each picture, shape and line of text is one. */
	private static int frame(Overlay box)
	{
		int[] drawn = {0};
		BufferedImage screen = new BufferedImage(800, 800, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = screen.createGraphics();
		g.setComposite(new Composite()
		{
			@Override
			public CompositeContext createContext(ColorModel from, ColorModel to, RenderingHints hints)
			{
				drawn[0]++;
				return AlphaComposite.SrcOver.createContext(from, to, hints);
			}
		});
		box.render(g);
		g.dispose();
		return drawn[0];
	}

	private static Object picture(Overlay box) throws ReflectiveOperationException
	{
		for (Field f : box.getClass().getDeclaredFields())
		{
			if (f.getType() == Drawn.class)
			{
				f.setAccessible(true);
				Field picture = Drawn.class.getDeclaredField("picture");
				picture.setAccessible(true);
				return picture.get(f.get(box));
			}
		}
		throw new AssertionError(box.getClass().getSimpleName() + " keeps no Drawn. " + KEEP);
	}

	@Test
	public void aBoxIsDrawnAgainOnlyWhenItChanges() throws Exception
	{
		Set<String> need = named("[\\w.]*Overlay(Panel)?\\b");
		need.removeAll(MOVING.keySet());
		for (NibTrackerConfig.OverlayStyle style : NibTrackerConfig.OverlayStyle.values())
		{
			Map<String, Case> boxes = boxes(style);
			assertEquals("Every box on the game screen is tried here. " + KEEP, need, new TreeSet<>(boxes.keySet()));
			for (Map.Entry<String, Case> b : boxes.entrySet())
			{
				String which = b.getKey() + ", " + style + ". ";
				Case c = b.getValue();
				frame(c.box);
				Object first = picture(c.box);
				assertTrue(which + "No picture was kept. " + KEEP + " If it does use Drawn, give it something to show in boxes().", first != null);
				for (int i = 0; i < 3; i++)
				{
					c.again.run();
					assertEquals(which + "An unchanged frame puts one kept picture on the screen and nothing else. " + KEEP, 1, frame(c.box));
					assertSame(which + "It was drawn again with nothing changed: something passed to Drawn.show is new every time (give it equals, or pass what it's made of). " + KEEP, first, picture(c.box));
				}
				c.change.run();
				frame(c.box);
				assertNotSame(which + "It changed and still shows the old picture: pass everything it depends on to Drawn.show.", first, picture(c.box));
			}
		}
	}

	@Test
	public void aFrameDoesNoSlowWork() throws IOException
	{
		List<String> bad = new ArrayList<>();
		for (Map.Entry<String, String> s : sources().entrySet())
		{
			Matcher m = Pattern.compile("Dimension render\\(Graphics2D \\w+\\)|void renderItemOverlay\\(").matcher(s.getValue());
			while (m.find())
			{
				Matcher slow = Pattern.compile(SLOW_IN_A_FRAME).matcher(body(s.getValue(), m.start()));
				while (slow.find())
				{
					bad.add(s.getKey() + ": " + slow.group());
				}
			}
		}
		assertTrue("render runs every frame. Do this where the change comes in, or in the function given to Drawn.show: " + bad + "\n" + KEEP, bad.isEmpty());
	}

	@Test
	public void longListsAreNotSearchedInMorePlaces() throws IOException
	{
		List<String> bad = new ArrayList<>();
		for (Object[] rule : LONG_LISTS)
		{
			@SuppressWarnings("unchecked")
			Map<String, Integer> limits = (Map<String, Integer>) rule[1];
			for (Map.Entry<String, String> s : sources().entrySet())
			{
				int n = 0, limit = limits.getOrDefault(s.getKey(), 0);
				for (Matcher m = Pattern.compile((String) rule[0]).matcher(s.getValue()); m.find(); )
				{
					n++;
				}
				if (n > limit)
				{
					bad.add(s.getKey() + ": " + n + " (limit " + limit + "). " + rule[2]);
				}
			}
		}
		assertTrue(String.join("\n", bad) + "\n" + NEVER, bad.isEmpty());
	}

	@Test
	public void eventsThatComeOftenAreLeftAtOnce() throws IOException
	{
		List<String> bad = new ArrayList<>();
		for (Map.Entry<String, String> s : sources().entrySet())
		{
			Matcher m = Pattern.compile("@Subscribe[^{]*?void \\w+\\((?:final )?(?:[\\w.]+\\.)?(" + OFTEN + ") \\w+\\)").matcher(s.getValue());
			while (m.find())
			{
				String key = s.getKey() + " " + m.group(1), first = QUICK.get(key), body = body(s.getValue(), m.start());
				if (first == null || !body.substring(1).trim().startsWith("if (" + first))
				{
					bad.add(key);
				}
			}
		}
		assertTrue("These events come many times a tick: " + bad + ". Use GameTick, VarbitChanged or a spawn event instead. Where only this one will do, "
			+ "its first line leaves unless it's the one script or widget wanted, and it's named in QUICK in SpeedTest.", bad.isEmpty());
	}

	/** The side panel, open or closed. */
	private static final class Side extends GoalsPanel
	{
		private boolean open;

		Side()
		{
			super(null, null, null);
		}

		@Override
		public boolean isShowing()
		{
			return open;
		}
	}

	private static List<Component> parts(Container c)
	{
		List<Component> out = new ArrayList<>();
		for (Component p : c.getComponents())
		{
			out.add(p);
			if (p instanceof Container)
			{
				out.addAll(parts((Container) p));
			}
		}
		return out;
	}

	@Test
	public void aClosedPanelIsNotBuilt() throws IOException
	{
		String how = "Nobody sees a closed side panel. Keep what it would show, and build it once when it opens, as GoalsPanel.show does with isShowing(). ";
		assertEquals("Every side panel is tried here: " + how, Collections.singleton("GoalsPanel"), named("[\\w.]*PluginPanel\\b"));
		Side panel = new Side();
		List<Component> before = parts(panel);
		panel.show("Nib Tracker", "Hello", new ArrayList<>(), new GoalsPanel.Extras());
		panel.showSends(null);
		panel.redraw();
		assertTrue(how, before.equals(parts(panel)));
		panel.open = true;
		panel.redraw();
		assertTrue("An open panel shows nothing, so this tests nothing.", parts(panel).size() > before.size());
	}
}
