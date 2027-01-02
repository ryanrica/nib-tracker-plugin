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
	private static final String BANK = "{\"kind\":\"bank\",\"id\":\"b1\",\"data\":{\"name\":\"Your bank\",\"tabs\":[{\"n\":\"Most <b>used\",\"i\":995,\"c\":\"995,,,385\"},{\"n\":\"Gear\",\"i\":11864,\"c\":\"11864\"}]}}";

	private static final String STOP = "{\"n\":\"Cath<b>erby\",\"x\":2813,\"y\":3463,\"p\":0,\"way\":{\"n\":\"Camelot Teleport\",\"x\":2757,\"y\":3478,\"p\":0,\"s\":[\"Run east\"]},\"do\":[\"Herb: pick\"],\"at\":[[\"Catherby\",\"herb\"]]}";
	private static final String RUN = "{\"kind\":\"run\",\"id\":\"n1\",\"data\":{\"name\":\"Herb run\",\"stops\":[" + STOP + "," + STOP.replace("Cath<b>erby", "Ardougne").replace("\"way\"", "\"was\"") + "]}}";

	private final List<String> did = new ArrayList<>();
	private final List<List<String>> asked = new ArrayList<>();
	private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);
	private String answer = "{\"ok\":true,\"sends\":[]}";
	private boolean on = true, sync = true, playing = true, planner = true, bankTags = true, anotherAccount;
	private String key = "btk_test";
	private long now = 1_000_000;
	private String panel, kept = "", keptBank = "", keptRun = "";
	private SentRun shown;
	private String started;
	private boolean slow;
	private Runnable late;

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

		@Override
		public String sentBring()
		{
			return keptBring;
		}

		@Override
		public void sentBring(String bring)
		{
			keptBring = bring;
		}

		@Override
		public String sentRun()
		{
			return keptRun;
		}

		@Override
		public void sentRun(String progress)
		{
			keptRun = progress;
		}

		@Override
		public String sentBank()
		{
			return keptBank;
		}

		@Override
		public void sentBank(String id)
		{
			keptBank = id;
		}
	};

	private String keptPath, keptBring = "";
	private final java.util.Set<String> plugins = new java.util.HashSet<>();
	private boolean there;
	private String next;

	private final SiteSends sends = new SiteSends(new NibTrackerApi(null, new Gson())
	{
		@Override
		void sent(String k, JsonObject who, List<String> have, String run, Consumer<JsonObject> done)
		{
			asked.add(new ArrayList<>(have));
			started = run;
			if (slow)
			{
				late = () -> done.accept(json(answer));
				return;
			}
			done.accept(answer == null ? null : json(answer));
		}
	}, config, executor, new SentRoute(null, null, null, null, null, null, null, null, null, null, null, null)
	{
		@Override
		boolean show(String name, WorldPoint to, List<RouteSteps.Way> ways, RouteClick.End end)
		{
			did.add("route " + name + " " + to.getX() + "," + to.getY() + "," + to.getPlane());
			return planner;
		}

		@Override
		boolean on(String plugin)
		{
			return plugins.contains(plugin);
		}

		@Override
		void tell(String plugin, String what, Map<String, Object> data)
		{
			did.add(plugin + " " + what + " " + new java.util.TreeMap<>(data));
		}

		@Override
		RouteProgress progress()
		{
			return null;
		}

		@Override
		void trim(SentRun run)
		{
			run.trim(Collections.emptyList(), now);
		}

		@Override
		boolean show(SentRun run)
		{
			shown = run;
			did.add("run " + run.name + " at " + run.stop().name);
			return planner;
		}

		@Override
		boolean nextStop()
		{
			shown.skip();
			return shown.over();
		}

		@Override
		boolean tick()
		{
			return there;
		}

		@Override
		String arrived()
		{
			return next;
		}

		@Override
		void bring(List<RunBag.Pack> packs, Map<Integer, Integer> cells)
		{
			did.add("bring " + cells + packs.stream().map(p -> " " + p.parts + p.things.stream().map(t -> t.count + "x" + t.item + " " + t.kind).collect(java.util.stream.Collectors.toList())
				+ p.casts.stream().map(c -> c.name + c.items).collect(java.util.stream.Collectors.joining()))
				.collect(java.util.stream.Collectors.joining()));
		}

		@Override
		void clear()
		{
			did.add("clear route");
		}
	}, new SentSetup(null, null, null, null, null, null, null, null, null)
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
		Map<Integer, Integer> cells(String name)
		{
			return Collections.singletonMap(4, name.length());
		}

		@Override
		boolean showBank(List<Tab> tabs)
		{
			tabs.forEach(t -> did.add("bank " + t.name + " " + t.icon + " " + Arrays.toString(t.cells)));
			return bankTags;
		}

		@Override
		int bankTabs()
		{
			return 2;
		}

		@Override
		boolean login()
		{
			return anotherAccount;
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
		String savedPath()
		{
			return keptPath;
		}

		@Override
		void savePath(String saved)
		{
			keptPath = saved;
		}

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
		sends.start(() -> playing ? new JsonObject() : null, msg -> did.add("say " + msg), s -> panel = s == null ? "off" : s.toString());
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
		assertTrue(((java.util.concurrent.Delayed) executor.getQueue().peek()).getDelay(TimeUnit.MILLISECONDS) > 5_000);
		now += 7_000;
		focus(true);
		assertEquals(2, asked.size());
	}

	@Test
	public void asksAtOnceWhenAReplyItGetsAnywaySaysSomethingIsWaiting()
	{
		sends.heard(json("{\"ok\":true,\"waiting\":false}"));
		sends.heard(json("{\"ok\":true}")); // a server that doesn't say
		sends.heard(json("{\"ok\":false,\"error\":\"rate_limited\"}"));
		sends.heard(null);
		assertEquals(0, asked.size());
		answer = reply(ROUTE);
		sends.heard(json("{\"ok\":true,\"waiting\":true}"));
		assertEquals(1, asked.size());
		assertTrue(panel, panel.contains("Vorkath"));
		on = false;
		sends.heard(json("{\"ok\":true,\"waiting\":true}"));
		assertEquals(1, asked.size());
	}

	@Test
	public void comingBackToTheGameAsksWithoutAFocusChange()
	{
		sends.tick(0); // playing
		sends.tick(100); // two seconds of watching isn't leaving
		sends.tick(10);
		assertEquals(0, asked.size());
		sends.tick(240);
		sends.tick(270); // away on the website, in a window RuneLite can't see, such as over a remote desktop
		assertEquals(0, asked.size());
		sends.tick(5);
		assertEquals(1, asked.size());
		sends.tick(0);
		assertEquals(1, asked.size());
	}

	@Test
	public void comingBackWaitsWhileTheWebsiteHasJustAnswered()
	{
		sends.heard(json("{\"ok\":true,\"waiting\":false}"));
		now += 20_000;
		sends.tick(300);
		sends.tick(0);
		assertEquals(0, asked.size());
		now += 54_000;
		sends.tick(20);
		assertEquals(0, asked.size());
		now += 1_000;
		sends.tick(20); // 75 seconds since the last answer, and none has come since
		assertEquals(1, asked.size());

		now += 20_000;
		sends.tick(300);
		sends.tick(0);
		now += 10_000;
		sends.heard(json("{\"ok\":true,\"waiting\":false}")); // this one answers it
		now += 80_000;
		sends.tick(20);
		assertEquals(1, asked.size());
	}

	@Test
	public void clickingEveryTenSecondsForAnHourCostsNothingWhileXpIsSentAnyway()
	{
		for (int s = 0; s < 3_600; s++, now += 1_000)
		{
			if (s % 66 == 0) // the plugin's XP goes a minute at a time, from the first gain after the last
			{
				sends.heard(json("{\"ok\":true,\"waiting\":false}"));
			}
			sends.tick(s % 10 * 50);
		}
		assertEquals(0, asked.size());
	}

	@Test
	public void clickingEveryTenSecondsForAnHourAsksLessThanOnceAMinute()
	{
		for (int s = 0; s < 3_600; s++, now += 1_000)
		{
			sends.tick(s % 10 * 50);
		}
		assertTrue("asked " + asked.size() + " times", asked.size() > 30 && asked.size() < 50);
	}

	@Test
	public void checkNowAsksAtOnceAndSaysWhenThereIsNothing()
	{
		focus(true);
		sends.check(null);
		assertEquals(2, asked.size());
		assertTrue(panel, panel.contains("Nothing new"));
		answer = null;
		sends.check(null);
		assertTrue(panel, panel.contains("Website not reached"));
		answer = "{\"ok\":false,\"error\":\"bad_key\"}";
		sends.check(null);
		assertTrue(panel, panel.contains("plugin key"));
	}

	@Test
	public void checkNowBeforeLoggingInSaysSo()
	{
		playing = false;
		sends.check(null);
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
		sends.check(null);
		assertEquals(new ArrayList<>(Arrays.asList("r1", "s1")), asked.get(1));
		assertEquals(4, did.size());
	}

	@Test
	public void whatOneAccountGotIsNotSentToTheNext()
	{
		answer = reply(SETUP, BANK);
		sends.login();
		anotherAccount = true;
		answer = reply();
		sends.login();
		assertFalse(panel, panel.contains("vorkath ranged") || panel.contains("tag tabs"));
		sends.check(null);
		assertEquals(Arrays.asList("s1", "b1"), asked.get(1));
	}

	@Test
	public void laysOutAWholeBankOnceBesideABossesGear()
	{
		answer = reply(SETUP, BANK);
		focus(true);
		assertTrue(did.toString(), did.containsAll(Arrays.asList("bank Most used 995 [995, 0, 0, 385]", "bank Gear 11864 [11864]")));
		assertTrue(did.toString(), did.contains("say Nib Tracker: your bank is laid out in 2 tag tabs."));
		assertTrue(panel, panel.contains("vorkath ranged") && panel.contains("2 tag tabs"));
		answer = reply();
		sends.check(null);
		assertEquals(new ArrayList<>(Arrays.asList("s1", "b1")), asked.get(1));
		on = false;
		sends.settingsChanged();
		on = true;
		sends.settingsChanged(); // tabs already, so neither comes again
		assertEquals(Arrays.asList("s1", "b1"), asked.get(2));
	}

	@Test
	public void showsAFarmRunAndRemembersWhereItWas()
	{
		answer = reply(ROUTE, RUN);
		focus(true);
		assertEquals("say Nib Tracker: Herb run, 0 of 2 done. Next: Catherby.", did.get(3));
		assertTrue(panel, panel.contains("Herb run") && !panel.contains("Vorkath"));
		sends.nextStop();
		assertEquals("n1:20", keptRun);
		restart();
		assertEquals("run Herb run at Ardougne", did.get(did.size() - 3));
		next = "Herb run done.";
		sends.nextStop();
		assertEquals("n1:22", keptRun);
		assertEquals("say Nib Tracker: Herb run done.", did.get(did.size() - 1));
		assertFalse(panel, panel.contains("Herb run"));
		int before = did.size();
		answer = reply(RUN);
		restart();
		assertTrue(did.subList(before, did.size()).toString(), did.stream().skip(before).noneMatch(s -> s.startsWith("run")));
	}

	@Test
	public void aRunTakesWhatToBringFromItsBankTab()
	{
		answer = reply(RUN);
		focus(true);
		assertTrue(did.toString(), did.contains("bring {4=8}"));
		did.clear();
		answer = reply(ROUTE);
		restart();
		assertTrue(did.toString(), did.stream().noneMatch(s -> s.startsWith("bring")));
	}

	@Test
	public void aRunsSetupSaysHowManyToBringAndARestartKeepsIt()
	{
		String bring = "\"bring\":[{\"for\":[\"Herb run\"],\"items\":[[21483,7],[563,40,1],[5341,1,2],[556,15,3],[5,0],[6,1,9]],\"casts\":[[\"Falador\",563,556],[\"House\"],[\"<b>\",5]]}],\"items\"", setup = SETUP.replace("\"items\"", "\"tab\":\"Herb run\"," + bring);
		String want = "bring {4=8} [Herb run][7x21483 BAG, 40x563 RUNE, 1x5341 REMINDER, 15x556 LOOSE]Falador[563, 556]";
		answer = reply(setup, RUN);
		focus(true);
		assertTrue(did.toString(), did.contains(want));
		did.clear();
		answer = reply(RUN);
		restart();
		assertTrue(did.toString(), did.contains(want));
		did.clear();
		answer = reply(SETUP, RUN); // another setup's
		restart();
		assertTrue(did.toString(), did.contains("bring {4=8}"));
		assertEquals("", keptBring);
		assertEquals(0, SiteSends.parse(json(reply(SETUP.replace("\"items\"", "\"bring\":[7],\"items\"")))).size());
	}

	@Test
	public void aClearedOrReplacedRunStaysAway()
	{
		answer = reply(RUN);
		focus(true);
		sends.clearRoute();
		assertEquals("n1:11", keptRun);
		assertFalse(panel, panel.contains("Herb run"));
		keptRun = "";
		answer = reply(RUN, ROUTE);
		restart();
		assertEquals("n1:11", keptRun);
		assertTrue(panel, panel.contains("Vorkath"));
	}

	@Test
	public void saysWhenTheNextPartOfARunStarts()
	{
		answer = reply(RUN.replace("\"n\":\"Cath<b>erby\"", "\"run\":\"Herb run\",\"n\":\"Catherby\"").replace("\"n\":\"Ardougne\"", "\"run\":\"Tree run\",\"n\":\"Ardougne\""));
		focus(true);
		sends.nextStop();
		assertEquals("say Nib Tracker: Herb run done. Next: Tree run, Ardougne.", did.get(did.size() - 1));
	}

	/* The website hands everything out again to a RuneLite that has just started. */
	private void restart()
	{
		on = false;
		sends.settingsChanged();
		on = true;
		sends.settingsChanged();
	}

	@Test
	public void takesARunsStops()
	{
		SentRun r = SiteSends.parse(json(reply(RUN))).get(0).run;
		assertEquals(2, r.stops.size());
		SentRun.Stop s = r.stops.get(0);
		assertEquals("Catherby", s.name);
		assertEquals(new WorldPoint(2813, 3463, 0), s.place);
		assertEquals("Camelot Teleport", s.way.name);
		assertEquals(Collections.singletonList("Herb: pick"), s.jobs);
		assertEquals("herb", s.patches.get(0)[1]);
		assertNull(r.stops.get(1).way);
		assertNull(s.part);
		for (String bad : new String[]{RUN.replace("2813", "\"x\""), RUN.replace("\"do\"", "\"done\""), RUN.replace("Ardougne", ""),
			RUN.replace("\"herb\"]", "]"), "{\"kind\":\"run\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"stops\":[]}}", "{\"kind\":\"run\",\"id\":\"x\",\"data\":{\"name\":\"a\"}}"})
		{
			assertEquals(bad, 0, SiteSends.parse(json(reply(bad))).size());
		}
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
		sends.check(null);
		assertEquals(Collections.singletonList("r1"), asked.get(1)); // and it doesn't come back
	}

	@Test
	public void saysWhenYouAreThereAndWhatToDoNext()
	{
		answer = reply(ROUTE);
		focus(true);
		int before = did.size();
		sends.tick(0);
		assertEquals(before, did.size());
		there = true;
		next = "You're at Vorkath.";
		sends.tick(0);
		assertEquals(Collections.singletonList("say Nib Tracker: You're at Vorkath."), did.subList(before, did.size()));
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
			"{\"kind\":\"bank\",\"id\":\"x\",\"data\":{\"name\":\"a\"}}",
			"{\"kind\":\"bank\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"tabs\":[]}}",
			"{\"kind\":\"bank\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"tabs\":[{\"n\":\"Gear\",\"i\":995,\"c\":\",,\"}]}}",
			"{\"kind\":\"bank\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"tabs\":[{\"n\":\"Gear\",\"i\":995,\"c\":\"995,x\"}]}}",
			"{\"kind\":\"bank\",\"id\":\"x\",\"data\":{\"name\":\"a\",\"tabs\":[{\"n\":\"Gear\",\"i\":995,\"c\":\"995\"},{\"n\":\"\",\"i\":995,\"c\":\"995\"}]}}",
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
		assertTrue(s.cells.isEmpty());
	}

	@Test
	public void takesTheBossesNameAndPictureForTheTab()
	{
		answer = reply(SETUP.replace("\"items\"", "\"tab\":\"Vor<b>kath\",\"icon\":21992,\"items\""));
		focus(true);
		assertTrue(did.toString(), did.contains("setup Vorkath 21992 {0=11864, 4=385, 5=385}"));
	}

	@Test
	public void takesWhatToClickAndWhomToLookFor()
	{
		String torfinn = "{\"n\":\"<b>Torfinn\",\"o\":\"Ungael\",\"x\":2641,\"y\":3697,\"p\":0,\"s\":\"Right-click Torfinn\"}", manhole = "{\"n\":\"Manhole\",\"o\":\"Climb-down\",\"x\":3236,\"y\":3458,\"p\":0}";
		String way = "\"ways\":[{\"n\":\"Varrock teleport\",\"x\":3213,\"y\":3424,\"p\":0,\"s\":[\"Run\"],\"in\":true,\"c\":[" + manhole + "]}]";
		SiteSends.Send s = SiteSends.parse(json(reply(ROUTE.replace("\"p\":0}", "\"p\":0," + way + ",\"click\":[" + String.join(",", torfinn, torfinn, torfinn, torfinn) + "],\"see\":[\"Vorkath\",\"\"]}")))).get(0);
		assertEquals(3, s.end.clicks.size());
		assertEquals("torfinn", s.end.clicks.get(0).name);
		assertEquals("ungael", s.end.clicks.get(0).option);
		assertEquals("Right-click Torfinn", s.end.clicks.get(0).say);
		assertEquals(new WorldPoint(2641, 3697, 0), s.end.clicks.get(0).at);
		assertEquals(Collections.singletonList("Vorkath"), s.end.bosses);
		assertTrue(s.ways.get(0).inside);
		assertEquals("manhole", s.ways.get(0).clicks.get(0).name);
		assertEquals(RouteClick.End.NONE, SiteSends.parse(json(reply(ROUTE))).get(0).end);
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

	@Test
	public void startsASavedRunPressedDuringAnotherCheck()
	{
		slow = true;
		sends.check(null);
		sends.check("Iron Nib/r1");
		assertNull(started);
		slow = false;
		late.run();
		assertEquals("Iron Nib/r1", started);
		assertEquals(2, asked.size());
	}

	private void startOwn(boolean saved)
	{
		PatchGroups.Group g = new PatchGroups.Group(saved ? "Iron Nib/r1" : "mine:1", "Trees");
		g.saved = saved;
		sends.startRun(g, of -> new SentRun("", of.name, Collections.singletonList(new SentRun.Stop("Lumbridge", new WorldPoint(3193, 3231, 0), null,
			Collections.singletonList("Tree: plant"), Collections.singletonList(new String[]{"Lumbridge", "tree"}), null))));
	}

	@Test
	public void startsAnOwnRunWithoutTheWebsite()
	{
		on = false;
		sends.settingsChanged();
		int before = asked.size();
		startOwn(false);
		assertTrue(did.toString(), did.contains("run Trees at Lumbridge"));
		assertEquals(before, asked.size());
		assertEquals("", keptRun);
		assertFalse(panel, "off".equals(panel));
	}

	@Test
	public void aRunSavedOnTheWebsiteStartsThereWhileItsSendsAreOn()
	{
		answer = reply(SETUP, RUN.replace("\"stops\"", "\"all\":true,\"stops\""));
		startOwn(true);
		assertEquals("Iron Nib/r1", started);
		assertTrue(did.toString(), did.contains("run Herb run at Catherby"));
		startOwn(false);
		assertTrue(did.toString(), did.contains("run Trees at Lumbridge"));
		// The website's is over, so it doesn't come back after a restart.
		assertEquals("n1:11", keptRun);
	}

	@Test
	public void startsASavedRun()
	{
		answer = reply(SETUP, RUN.replace("\"stops\"", "\"all\":true,\"stops\""));
		sends.check("Iron Nib/r1");
		assertEquals("Iron Nib/r1", started);
		assertTrue(did.toString(), did.contains("run Herb run at Catherby"));
		assertTrue(did.stream().anyMatch(d -> d.startsWith("setup ")));
		sends.check(null);
		assertNull(started);
	}

	private static final String PATH = "{\"kind\":\"path\",\"id\":\"p1\",\"data\":{\"name\":\"Desert Treasure II\",\"steps\":["
		+ "{\"id\":\"1\",\"type\":\"quest\",\"title\":\"Druidic Ritual\",\"params\":{\"quest\":\"Druidic Ritual\",\"x\":2916,\"y\":3484,\"p\":0},\"info\":\"Talk to Kaqemeex\"},"
		+ "{\"id\":\"2\",\"type\":\"skill_level\",\"title\":\"50 Firemaking\",\"params\":{\"skill\":\"Firemaking\",\"level\":50},\"info\":\"Burn maple logs\"},"
		+ "{\"id\":\"3\",\"type\":\"item_owned\",\"title\":\"Rune crossbow\",\"params\":{\"item\":\"Rune crossbow\",\"itemId\":9185,\"qty\":1},\"info\":\"Buy it in Keldagrim\"},"
		+ "{\"id\":\"4\",\"type\":\"quest\",\"title\":\"The Dig Site\",\"params\":{\"quest\":\"The Dig Site\",\"x\":3363,\"y\":3337,\"p\":0},\"info\":\"\"}]}}";
	private final GoalProgress.Facts facts = new GoalProgress.Facts();

	private void path(String... quests)
	{
		if (facts.levels.isEmpty())
		{
			firemaking(36);
		}
		quests(quests);
		sends.looks(g -> GoalTracker.row(g, GoalProgress.compute(g, facts), "https://nibtracker.com"));
		answer = reply(PATH);
		sends.check(null);
		answer = reply();
	}

	private void firemaking(int level)
	{
		facts.levels.put("firemaking", level);
		facts.xp.put("firemaking", level * 1000L);
	}

	private void quests(String... done)
	{
		for (String q : done)
		{
			facts.quests.put(q.toLowerCase(), "FINISHED");
		}
	}

	@Test
	public void takesAPathAndGoesOnAsItsStepsAreDone()
	{
		path();
		assertTrue(did.toString(), did.contains("say Nib Tracker: Desert Treasure II, step 1 of 4: Druidic Ritual."));
		assertTrue(did.toString(), did.contains("route Druidic Ritual 2916,3484,0"));
		assertTrue(panel, panel.contains("1/4 Druidic Ritual: Talk to Kaqemeex (way) (on)"));

		facts.quests.put("druidic ritual", "IN_PROGRESS");
		plugins.add("Quest Helper");
		did.clear();
		sends.follow();
		assertEquals("[clear route]", did.toString());
		assertTrue(panel, panel.contains("Right-click it in your quest list"));

		quests("Druidic Ritual");
		sends.follow();
		assertTrue(did.toString(), did.contains("say Nib Tracker: Druidic Ritual done. Step 2 of 4: 50 Firemaking."));
		assertTrue(panel, panel.contains("2/4 50 Firemaking: You're 36. Burn maple logs"));
		did.clear();
		sends.follow();
		assertEquals("[]", did.toString());

		firemaking(50);
		sends.follow();
		assertTrue(panel, panel.contains("3/4 Rune crossbow"));
		facts.bankSeen = true;
		facts.bank.put("rune crossbow", 1L);
		sends.follow();
		assertTrue(did.toString(), did.contains("route The Dig Site 3363,3337,0"));
		quests("The Dig Site");
		sends.follow();
		assertTrue(did.toString(), did.contains("say Nib Tracker: The Dig Site done. That was the last step to Desert Treasure II."));
		assertFalse(panel, panel.contains("Desert Treasure II"));
	}

	@Test
	public void aPathPartlyDoneStartsAtItsFirstOpenStep()
	{
		firemaking(99);
		path("Druidic Ritual");
		assertTrue(panel, panel.contains("3/4 Rune crossbow"));
		assertFalse(did.toString(), did.stream().anyMatch(d -> d.startsWith("route")));
	}

	@Test
	public void aPathAlreadyDoneSaysSo()
	{
		facts.bankSeen = true;
		facts.bank.put("rune crossbow", 1L);
		firemaking(50);
		path("Druidic Ritual", "The Dig Site");
		assertTrue(did.toString(), did.contains("say Nib Tracker: Desert Treasure II is done already."));
		assertFalse(panel, panel.contains("Desert Treasure II"));
	}

	@Test
	public void aPathIsKeptForItsCharacterAndNeverGoesBack()
	{
		path("Druidic Ritual");
		facts.quests.clear();
		String main = keptPath;
		keptPath = null;
		sends.login();
		sends.follow();
		assertFalse(panel, panel.contains("Desert Treasure II"));
		keptPath = main;
		did.clear();
		sends.login();
		sends.follow();
		assertTrue(panel, panel.contains("2/4 50 Firemaking"));
		assertTrue(did.toString(), did.stream().noneMatch(d -> d.startsWith("route") || d.startsWith("say")));
		now += 60_000;
		sends.check(null);
		assertTrue(asked.toString(), asked.get(asked.size() - 1).contains("p1"));
	}

	@Test
	public void aPathLeavesTheirOwnRouteAlone()
	{
		answer = reply(ROUTE);
		sends.check(null);
		path();
		assertFalse(did.toString(), did.contains("route Druidic Ritual 2916,3484,0"));
		assertTrue(panel, panel.contains("Druidic Ritual: Talk to Kaqemeex (way)"));
		quests("Druidic Ritual");
		sends.follow();
		assertFalse(did.toString(), did.contains("clear route"));
		sends.showStep();
		assertFalse(did.toString(), did.stream().anyMatch(d -> d.startsWith("route 50")));
	}

	@Test
	public void aPathThatsLetGoStaysAway()
	{
		path();
		sends.clearPath();
		assertTrue(did.toString(), did.contains("clear route"));
		sends.login();
		sends.follow();
		assertFalse(panel, panel.contains("Desert Treasure II"));
		assertTrue(asked.get(asked.size() - 1).toString(), keptPath.startsWith("4 "));
	}

	@Test
	public void noPathWhileSendsAreOff()
	{
		path();
		on = false;
		sends.settingsChanged();
		quests("Druidic Ritual");
		did.clear();
		sends.follow();
		assertEquals("[]", did.toString());
		on = true;
		sends.settingsChanged();
		assertTrue(panel, panel.contains("2/4 50 Firemaking"));
	}

	@Test
	public void anItemsGuideIsNotEnoughRunesWhenThatsOn()
	{
		plugins.add("Not Enough Runes");
		path("Druidic Ritual");
		firemaking(50);
		sends.follow();
		sends.openStep();
		assertTrue(did.toString(), did.contains("notenoughrunes displayItemById {itemId=9185}"));
	}
}
