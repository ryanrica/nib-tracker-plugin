package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.FocusChanged;
import org.junit.After;
import org.junit.Test;

/** What the player sent from the website: when the plugin asks for it, what it accepts, and what it does with it. */
public class SiteSendsTest
{
	private static final String ROUTE = "{\"kind\":\"route\",\"id\":\"r1\",\"data\":{\"name\":\"Vorkath\",\"x\":2272,\"y\":4054,\"p\":0}}";
	private static final String SETUP = "{\"kind\":\"setup\",\"id\":\"s1\",\"data\":{\"name\":\"vorkath ranged\",\"items\":[[0,11864],[4,385],[5,385]]}}";

	private final List<String> did = new ArrayList<>();
	private final List<List<String>> asked = new ArrayList<>();
	private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);
	private String answer = "{\"ok\":true,\"sends\":[]}";
	private boolean on = true, sync = true, playing = true, planner = true, bankTags = true;
	private String key = "btk_test";
	private long now = 1_000_000;
	private String panel, kept = "";

	private final NibTrackerConfig config = new NibTrackerConfig()
	{
		@Override
		public boolean siteSends()
		{
			return on;
		}

		@Override
		public boolean syncEnabled()
		{
			return sync;
		}

		@Override
		public String pluginKey()
		{
			return key;
		}

		@Override
		public String sentSetup()
		{
			return kept;
		}

		@Override
		public void sentSetup(String id)
		{
			kept = id;
		}
	};

	private boolean there;
	private String next;

	private final SiteSends sends = new SiteSends(new NibTrackerApi(null, new Gson())
	{
		@Override
		void sent(String k, List<String> have, Consumer<JsonObject> done)
		{
			asked.add(new ArrayList<>(have));
			done.accept(answer == null ? null : json(answer));
		}
	}, config, executor, new SentRoute(null, null, null, null, null, null, null, null)
	{
		@Override
		boolean show(String name, WorldPoint to, List<RouteSteps.Way> ways)
		{
			did.add("route " + name + " " + to.getX() + "," + to.getY() + "," + to.getPlane());
			return planner;
		}

		@Override
		boolean tick()
		{
			return there;
		}

		@Override
		String next()
		{
			return next;
		}

		@Override
		void clear()
		{
			did.add("clear route");
		}
	}, new SentSetup(null, null, null, null, null, null, null, null)
	{
		@Override
		void start()
		{
		}

		@Override
		boolean show(String name, int icon, Map<Integer, Integer> cells)
		{
			did.add("setup " + name + " " + icon + " " + cells);
			return bankTags;
		}

		@Override
		String tab()
		{
			return "vorkath";
		}

		@Override
		void clear()
		{
			did.add("clear setup");
		}
	})
	{
		@Override
		long now()
		{
			return now;
		}

		@Override
		void onClient(Runnable r)
		{
			r.run();
		}
	};

	{
		sends.start(() -> playing, msg -> did.add("say " + msg), s -> panel = s == null ? "off" : s.toString());
	}

	@After
	public void stop()
	{
		executor.shutdownNow();
	}

	private static JsonObject json(String s)
	{
		return new JsonParser().parse(s).getAsJsonObject();
	}

	private static String reply(String... sends)
	{
		return "{\"ok\":true,\"sends\":[" + String.join(",", sends) + "]}";
	}

	private void focus(boolean focused)
	{
		FocusChanged e = new FocusChanged();
		e.setFocused(focused);
		sends.onFocusChanged(e);
	}

	@Test
	public void asksOnlyWithTheSwitchSyncAndAKeyOnWhilePlaying()
	{
		on = false;
		focus(true);
		on = true;
		sync = false;
		focus(true);
		sync = true;
		key = " ";
		focus(true);
		key = "btk_test";
		playing = false;
		focus(true);
		playing = true;
		focus(false);
		assertEquals(0, asked.size());
		focus(true);
		assertEquals(1, asked.size());
	}

	@Test
	public void clickingInAndOutAsksOnceEveryTenSeconds()
	{
		focus(true);
		now += 3_000;
		focus(true);
		focus(true);
		assertEquals(1, asked.size());
		// The second click still gets its check, once the ten seconds are up.
		assertEquals(1, executor.getQueue().size());
		assertTrue(((java.util.concurrent.Delayed) executor.getQueue().peek()).getDelay(TimeUnit.MILLISECONDS) > 6_000);
		now += 7_000;
		focus(true);
		assertEquals(2, asked.size());
	}

	@Test
	public void checkNowAsksAtOnceAndSaysWhenThereIsNothing()
	{
		focus(true);
		sends.check();
		assertEquals(2, asked.size());
		assertTrue(panel, panel.contains("Nothing new"));
		answer = null;
		sends.check();
		assertTrue(panel, panel.contains("Website not reached"));
		answer = "{\"ok\":false,\"error\":\"bad_key\"}";
		sends.check();
		assertTrue(panel, panel.contains("plugin key"));
	}

	@Test
	public void checkNowBeforeLoggingInSaysSo()
	{
		playing = false;
		sends.check();
		assertEquals(0, asked.size());
		assertTrue(panel, panel.contains("Log in"));
	}

	@Test
	public void showsWhatWasSentOnceAndSaysWhatItHas()
	{
		answer = reply(ROUTE, SETUP);
		focus(true);
		assertEquals("route Vorkath 2272,4054,0", did.get(0));
		assertTrue(did.toString(), did.contains("setup vorkath ranged 0 {0=11864, 4=385, 5=385}"));
		assertTrue(did.toString(), did.contains("say Nib Tracker: showing the way to Vorkath."));
		assertTrue(did.toString(), did.contains("say Nib Tracker: \"vorkath ranged\" is in your bank as the tag tab \"vorkath\"."));
		assertTrue(panel, panel.contains("Vorkath") && panel.contains("vorkath ranged"));
		answer = reply();
		sends.check();
		assertEquals(new ArrayList<>(Arrays.asList("r1", "s1")), asked.get(1));
		assertEquals(4, did.size());
	}

	@Test
	public void saysWhichPluginIsMissing()
	{
		planner = false;
		bankTags = false;
		answer = reply(ROUTE, SETUP);
		focus(true);
		assertTrue(did.toString(), did.stream().anyMatch(s -> s.startsWith("say") && s.contains("world map") && s.contains("Shortest Path")));
		assertTrue(did.toString(), did.stream().anyMatch(s -> s.startsWith("say") && s.contains("Bank Tags")));
	}

	@Test
	public void clearingTheRouteTakesItOffThePanel()
	{
		answer = reply(ROUTE);
		focus(true);
		sends.clearRoute();
		assertEquals("clear route", did.get(did.size() - 1));
		assertFalse(panel, panel.contains("Vorkath"));
		answer = reply();
		sends.check();
		assertEquals(Collections.singletonList("r1"), asked.get(1)); // and it doesn't come back
	}

	@Test
	public void saysWhenYouAreThereAndWhatToDoNext()
	{
		answer = reply(ROUTE);
		focus(true);
		int before = did.size();
		sends.tick();
		assertEquals(before, did.size());
		there = true;
		next = "Torfinn's boat: He sails you to Ungael";
		sends.tick();
		next = null;
		sends.tick();
		assertEquals(Arrays.asList("say Nib Tracker: you're there. Torfinn's boat: He sails you to Ungael", "say Nib Tracker: you're there."), did.subList(before, did.size()));
		assertFalse(panel, panel.contains("Vorkath"));
	}

	@Test
	public void switchingItOffClearsEverything()
	{
		answer = reply(ROUTE, SETUP);
		focus(true);
		on = false;
		sends.settingsChanged();
		assertTrue(did.contains("clear route") && did.contains("clear setup"));
		assertEquals("off", panel);
		on = true;
		sends.settingsChanged(); // switched back on: asks straight away, for all but the setup, which is a tab already
		assertEquals(2, asked.size());
		assertEquals(Collections.singletonList("s1"), asked.get(1));
	}

	@Test
	public void aReplyThatComesAfterSwitchingOffIsDropped()
	{
		on = false;
		sends.settingsChanged();
		did.clear();
		sends.apply(json(reply(ROUTE)), false);
		assertEquals(Collections.emptyList(), did);
	}

	@Test
	public void onlyTakesWhatItKnows()
	{
		assertEquals(2, SiteSends.parse(json(reply(ROUTE, SETUP))).size());
		for (String bad : new String[]{
			"{\"kind\":\"command\",\"id\":\"x\",\"data\":{\"name\":\"a\"}}",
			"{\"kind\":\"route\",\"data\":{\"name\":\"a\",\"x\":1,\"y\":1,\"p\":0}}",
			"{\"kind\":\"route\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"x\":-1,\"y\":1,\"p\":0}}",
			"{\"kind\":\"route\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"x\":1,\"y\":20000,\"p\":0}}",
			"{\"kind\":\"route\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"x\":1,\"y\":1,\"p\":4}}",
			"{\"kind\":\"route\",\"id\":\"x\",\"data\":{\"name\":\"\",\"x\":1,\"y\":1,\"p\":0}}",
			"{\"kind\":\"route\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"x\":\"one\",\"y\":1,\"p\":0}}",
			"{\"kind\":\"setup\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"items\":[]}}",
			"{\"kind\":\"setup\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"items\":[[400,385]]}}",
			"{\"kind\":\"setup\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"items\":[[0]]}}",
			"{\"kind\":\"setup\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"items\":\"385\"}}",
			"\"route\"", "null"})
		{
			assertEquals(bad, 0, SiteSends.parse(json(reply(bad))).size());
		}
		assertEquals(0, SiteSends.parse(json("{\"ok\":true}")).size());
	}

	@Test
	public void namesArePlainText()
	{
		SiteSends.Send s = SiteSends.parse(json(reply("{\"kind\":\"route\",\"id\":\"x\",\"data\":{\"name\":\"<html><img=1>Vor<kath\",\"x\":1,\"y\":1,\"p\":0}}"))).get(0);
		assertEquals("Vorkath", s.name);
		assertNull(s.cells);
	}

	@Test
	public void takesTheBossesNameAndPictureForTheTab()
	{
		answer = reply(SETUP.replace("\"items\"", "\"tab\":\"Vor<b>kath\",\"icon\":21992,\"items\""));
		focus(true);
		assertTrue(did.toString(), did.contains("setup Vorkath 21992 {0=11864, 4=385, 5=385}"));
	}

	@Test
	public void takesTheStepsToAPlace()
	{
		String way = "{\"n\":\"Fremennik sea boots\",\"x\":2643,\"y\":3675,\"p\":0,\"s\":[\"Run\",\"\",\"<col=ff0000>Board\"]}";
		SiteSends.Send s = SiteSends.parse(json(reply(ROUTE.replace("\"p\":0}", "\"p\":0,\"ways\":[" + String.join(",", way, way, way, way) + "]}")))).get(0);
		assertEquals(3, s.ways.size());
		assertEquals("Fremennik sea boots", s.ways.get(0).name);
		assertEquals(new WorldPoint(2643, 3675, 0), s.ways.get(0).land);
		assertEquals(Arrays.asList("Run", "Board"), s.ways.get(0).steps);
		assertEquals(0, SiteSends.parse(json(reply(ROUTE.replace("\"p\":0}", "\"p\":0,\"ways\":\"boots\"}")))).size());
	}
}
