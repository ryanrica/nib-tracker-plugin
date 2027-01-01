package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

/** A farm run from the website: when a stop is over and which comes next, without the player pressing anything. */
public class SentRunTest
{
	private static final WorldPoint CATHERBY = new WorldPoint(2813, 3463, 0), ARDOUGNE = new WorldPoint(2670, 3374, 0),
		FALADOR = new WorldPoint(3058, 3311, 0), CAMELOT = new WorldPoint(2757, 3478, 0), CLOAK = new WorldPoint(2664, 3375, 0);
	private static final long NOW = 1_000_000_000;

	private final List<Routines.Patch> farm = new ArrayList<>();
	private final SentRun run = new SentRun("a1", "Herb run", Arrays.asList(
		stop("Catherby", CATHERBY, CAMELOT, "herb", "Herb: pick, then plant ranarr"),
		stop("Ardougne", ARDOUGNE, CLOAK, "herb", "Herb: pick, then plant ranarr"),
		stop("Falador", FALADOR, null, "tree", "Tree: check and clear, then plant yew. Optional: pay 10 cactus spines")));
	private WorldPoint was;

	private static SentRun.Stop stop(String name, WorldPoint at, WorldPoint land, String kind, String job)
	{
		return stop(name, at, land, kind, job, null);
	}

	private static SentRun.Stop stop(String name, WorldPoint at, WorldPoint land, String kind, String job, String part)
	{
		RouteSteps.Way way = land == null ? null : new RouteSteps.Way(name + " teleport", land, Collections.singletonList("Run to the patch"));
		return new SentRun.Stop(name, at, way, Collections.singletonList(job), Collections.singletonList(new String[]{name, kind}), part);
	}

	private void patch(String region, String kind, String state)
	{
		farm.removeIf(p -> p.region.equals(region) && p.kind.equals(kind));
		add(region, kind, state);
	}

	private void add(String region, String kind, String state)
	{
		Routines.Patch p = new Routines.Patch(region, "", "", "", 0, state.equals("growing") ? NOW + 1 : 0, state.equals("ready"));
		p.kind = kind;
		p.state = state;
		farm.add(p);
	}

	private void stand(WorldPoint at, int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			run.tick(at, was, farm, NOW);
			was = at;
		}
	}

	private static List<String> text(SentRun r)
	{
		return r.lines(Collections.singletonList(new RouteSteps.Line("Teleport: X", false, true))).stream()
			.map(l -> l.text + (l.done ? " (done)" : l.now ? " (now)" : "")).collect(Collectors.toList());
	}

	@Test
	public void goesOnOnceThePatchIsPlanted()
	{
		patch("Catherby", "herb", "ready");
		assertEquals(Arrays.asList("Teleport: X (now)", "Herb: pick, then plant ranarr"), text(run));
		assertEquals("0 of 3 done", run.count());
		assertEquals("Next: Ardougne", run.after());
		stand(CAMELOT, 5);
		assertFalse(run.there());
		stand(CATHERBY, 20);
		assertTrue(run.there());
		assertEquals(Collections.singletonList("Herb: pick, then plant ranarr (now)"), text(run));
		patch("Catherby", "herb", "empty");
		stand(CATHERBY, 20);
		assertEquals(0, run.at());
		patch("Catherby", "herb", "growing");
		stand(CATHERBY, 1);
		assertEquals(Collections.singletonList("Herb: pick, then plant ranarr (done)"), text(run));
		stand(CATHERBY, 3);
		assertEquals(1, run.at());
		assertFalse(run.there());
	}

	@Test
	public void anEmptyOrDeadPatchIsntDoneAndNorIsOneItHasNeverSeen()
	{
		stand(CATHERBY, 30);
		assertEquals(0, run.at());
		for (String state : Arrays.asList("dead", "diseased", "unknown", "ready"))
		{
			patch("Catherby", "herb", state);
			stand(CATHERBY, 30);
			assertEquals(state, 0, run.at());
		}
		patch("Catherby", "herb", "growing");
		add("Catherby", "herb", "empty"); // a second patch of the kind
		stand(CATHERBY, 30);
		assertEquals(0, run.at());
	}

	@Test
	public void aTeleportAwayAfterBeingThereGoesOnAndTheRestComesLater()
	{
		patch("Catherby", "herb", "ready");
		stand(CATHERBY, 6);
		stand(CLOAK, 1);
		assertEquals(1, run.at());
		assertEquals("a1:300", run.saved());
	}

	@Test
	public void aTeleportOnTheWayThereOrAStepOutOfThePatchDoesnt()
	{
		patch("Catherby", "herb", "ready");
		stand(new WorldPoint(3200, 3200, 0), 3);
		stand(CAMELOT, 3); // the way there
		assertEquals(0, run.at());
		stand(CATHERBY, 10);
		stand(new WorldPoint(2809, 3440, 0), 5); // the bank, by a jump that is no teleport away
		assertEquals(0, run.at());
	}

	@Test
	public void birdHousesNeedAllFourAndAMushtreeStaysThere()
	{
		WorldPoint valley = new WorldPoint(3764, 3757, 0), meadow = new WorldPoint(3677, 3882, 0);
		SentRun r = new SentRun("b", "Bird houses", Arrays.asList(
			stop("Fossil Island", valley, null, "birdhouse", "Bird houses: empty and rebuild all four"), stop("Falador", FALADOR, null, "tree", "Tree: check")));
		for (int i = 0; i < 3; i++)
		{
			add("Fossil Island", "birdhouse", "growing");
		}
		for (int i = 0; i < 10; i++)
		{
			r.tick(valley, valley, farm, NOW);
		}
		r.tick(meadow, valley, farm, NOW);
		r.tick(meadow, meadow, farm, NOW);
		assertEquals(0, r.at());
		add("Fossil Island", "birdhouse", "growing");
		for (int i = 0; i < 5; i++)
		{
			r.tick(meadow, meadow, farm, NOW);
		}
		assertEquals(1, r.at());
	}

	@Test
	public void aRunOfOnlySomeBirdHousesWaitsForThoseAlone()
	{
		SentRun r = new SentRun("", "Bird houses", Collections.singletonList(new SentRun.Stop("Mushroom Meadow", FALADOR, null, Collections.singletonList("2 bird houses"),
			Collections.singletonList(new String[]{"Fossil Island", "birdhouse", "Meadow North", "Meadow South"}), null)));
		farm.clear();
		for (String name : Arrays.asList("Meadow North", "Valley North", "Meadow South"))
		{
			r.trim(farm, NOW);
			assertFalse(name, r.over());
			Routines.Patch p = new Routines.Patch("Fossil Island", name, "", "", 0, NOW + 1, false);
			p.kind = "birdhouse";
			farm.add(p);
		}
		r.trim(farm, NOW);
		assertTrue(r.over());
	}

	@Test
	public void coralIsTheSeaweedTimeTrackingListsItAs()
	{
		SentRun r = new SentRun("c", "Coral", Collections.singletonList(stop("Great Conch", FALADOR, null, "coral", "Coral: pick")));
		add("Great Conch", "seaweed", "growing");
		for (int i = 0; i < 5; i++)
		{
			r.tick(FALADOR, FALADOR, farm, NOW);
		}
		assertTrue(r.over());
	}

	@Test
	public void staysToPayTheGardener()
	{
		run.bring(Collections.emptyList(), null, null, true);
		run.skip();
		run.skip();
		assertEquals("0 of 3 done", run.count()); // gone past, not done
		assertEquals("Last stop", run.after());
		patch("Falador", "tree", "ready");
		stand(FALADOR, 5);
		patch("Falador", "tree", "growing");
		stand(FALADOR, 10);
		assertEquals("Pay the gardener before you go (now)", text(run).get(1));
		stand(FALADOR, 20);
		assertTrue(run.over());
	}

	@Test
	public void doesntWaitForAPaymentTheyDidntBring()
	{
		run.skip();
		run.skip();
		patch("Falador", "tree", "ready");
		stand(FALADOR, 5);
		patch("Falador", "tree", "growing");
		stand(FALADOR, 2);
		assertEquals("[Tree: check and clear, then plant yew. Optional: pay 10 cactus spines (done)]", text(run).toString());
		stand(FALADOR, 2);
		assertTrue(run.over());
	}

	@Test
	public void aStopDoneOutOfTurnCountsAsOneAndTheRunGoesBackToItsOrder()
	{
		patch("Catherby", "herb", "ready");
		patch("Ardougne", "herb", "ready");
		stand(ARDOUGNE, 6);
		assertEquals("Ardougne", run.stop().name);
		assertTrue(run.there());
		assertEquals("0 of 3 done", run.count());
		assertEquals("Next: Catherby", run.after());
		patch("Ardougne", "herb", "growing");
		stand(ARDOUGNE, 5);
		assertEquals("Catherby", run.stop().name);
		assertEquals("1 of 3 done", run.count());
		assertEquals("Next: Falador", run.after());
		stand(CAMELOT, 1);
		assertEquals("Catherby", run.stop().name);
	}

	@Test
	public void passingAStopOutOfTurnLeavesItForItsTurn()
	{
		patch("Catherby", "herb", "ready");
		patch("Ardougne", "herb", "ready");
		stand(ARDOUGNE, 20); // for the seeds, say, not the patch
		stand(CAMELOT, 1);
		assertEquals("Catherby", run.stop().name);
		assertFalse(run.there());
		assertEquals("a1:000", run.saved());
		assertEquals("Next: Ardougne", run.after());
	}

	@Test
	public void aStopLeftAsItWasComesBackUntilItsDoneOrSkipped()
	{
		patch("Catherby", "herb", "ready");
		patch("Ardougne", "herb", "ready");
		patch("Falador", "tree", "ready");
		stand(CATHERBY, 10);
		stand(CLOAK, 1); // no seeds
		assertEquals("Ardougne", run.stop().name);
		assertEquals("0 of 3 done", run.count());
		run.skip();
		run.skip();
		assertEquals("Catherby", run.stop().name);
		assertEquals("Last stop", run.after());
		stand(CATHERBY, 10);
		stand(new WorldPoint(3200, 3200, 0), 1);
		assertEquals("Catherby", run.stop().name);
		assertFalse(run.there());
		run.skip();
		assertTrue(run.over());
		assertEquals("a1:222", run.saved());
	}

	@Test
	public void fruitPickedOffATreeThatStaysCountsAsDoneButAHerbPickedDoesNot()
	{
		for (String kind : Arrays.asList("fruit_tree", "herb"))
		{
			farm.clear();
			was = null;
			SentRun r = new SentRun("d", "Run", Arrays.asList(stop("Catherby", CATHERBY, CAMELOT, kind, "Pick"), stop("Ardougne", ARDOUGNE, CLOAK, "herb", "Pick")));
			patch("Catherby", kind, "ready");
			farm.get(0).progress = 1;
			walk(r, CATHERBY, 10);
			farm.get(0).progress = 0;
			walk(r, CATHERBY, 2);
			walk(r, CLOAK, 1);
			assertEquals("Ardougne", r.stop().name);
			assertEquals(kind, kind.equals("herb") ? "0 of 2 done" : "1 of 2 done", r.count());
		}
	}

	private void walk(SentRun r, WorldPoint at, int ticks)
	{
		for (int i = 0; i < ticks; i++)
		{
			r.tick(at, was, farm, NOW);
			was = at;
		}
	}

	private static final WorldPoint HARDWOODS = new WorldPoint(3706, 3836, 0), BY_VALLEY = new WorldPoint(3765, 3757, 0), BY_MEADOW = new WorldPoint(3679, 3815, 0),
		MEADOW_TREE = new WorldPoint(3676, 3871, 0), PENDANT = new WorldPoint(3763, 3869, 1), BY_NORTH = new WorldPoint(3677, 3882, 0), AFAR = new WorldPoint(3200, 3200, 0);

	/* A herb, then what's on Fossil Island, as the website sends it. */
	private SentRun island()
	{
		RouteSteps.Way pendant = new RouteSteps.Way("Digsite pendant: Fossil Island", PENDANT, Collections.singletonList("Run"));
		for (int i = 0; i < 3; i++)
		{
			add("Fossil Island", "hardwood", "ready");
		}
		for (String house : Arrays.asList("Verdant Valley (Northeast)", "Verdant Valley (Southwest)", "Mushroom Meadow (North)", "Mushroom Meadow (South)"))
		{
			house(house, 0);
		}
		return new SentRun("i", "My run", SentRun.split(Arrays.asList(
			stop("Catherby", CATHERBY, CAMELOT, "herb", "Herb: pick"),
			new SentRun.Stop("Fossil Island", BY_VALLEY, pendant, Collections.singletonList("4 bird houses: empty and refill"), Collections.singletonList(new String[]{"Fossil Island", "birdhouse"}), null),
			new SentRun.Stop("Fossil Island", HARDWOODS, pendant, Collections.singletonList("3 hardwoods: check, clear, then plant mahogany"), Collections.singletonList(new String[]{"Fossil Island", "hardwood"}), null))));
	}

	private void house(String name, long due)
	{
		farm.removeIf(p -> p.name.equals(name));
		Routines.Patch p = new Routines.Patch("Fossil Island", name, "", "", 0, due, due == 0);
		p.kind = "birdhouse";
		p.state = due == 0 ? "ready" : "growing";
		farm.add(p);
	}

	@Test
	public void theHardwoodsArentSkippedByGoingPastThemOnTheIsland()
	{
		SentRun r = island();
		assertEquals(5, r.stops.size());
		walk(r, PENDANT, 3); // early, before the herb
		assertEquals("Verdant Valley", r.stop().name);
		assertEquals("Take the Magic Mushtree to Verdant Valley", r.way(PENDANT).name);
		walk(r, MEADOW_TREE, 1); // the mushtree they fancied, not the one that was next
		assertEquals("Mushroom Meadow (north)", r.stop().name);
		walk(r, HARDWOODS, 10);
		assertEquals("Fossil Island", r.stop().name);
		walk(r, BY_VALLEY, 8);
		assertEquals("Verdant Valley", r.stop().name);
		walk(r, AFAR, 1); // no saplings with them
		assertEquals("0 of 5 done", r.count());
		assertEquals("Catherby", r.stop().name);
		walk(r, HARDWOODS, 6);
		assertEquals("Fossil Island", r.stop().name);
		farm.removeIf(p -> p.kind.equals("hardwood"));
		for (int i = 0; i < 3; i++)
		{
			add("Fossil Island", "hardwood", "growing");
		}
		walk(r, HARDWOODS, 4);
		assertEquals("1 of 5 done", r.count());
		assertEquals("Mushroom Meadow (south)", r.stop().name); // the nearest thing left, not the herb across the sea
		assertNull(r.way(HARDWOODS)); // close enough to walk
	}

	@Test
	public void theLastBirdHouseIsAskedForUntilItsBuilt()
	{
		SentRun r = island();
		walk(r, PENDANT, 1);
		walk(r, BY_VALLEY, 6);
		house("Verdant Valley (Northeast)", NOW + 1);
		walk(r, BY_VALLEY, 1);
		assertEquals("2 bird houses: empty and refill (1 left) (now)", text(r).get(0));
		house("Verdant Valley (Southwest)", NOW + 1);
		walk(r, BY_VALLEY, 4);
		assertEquals("Mushroom Meadow (north)", r.stop().name);
		assertEquals("Take the Magic Mushtree to Mushroom Meadow", r.way(BY_VALLEY).name);
		assertEquals("Mushroom Meadow", r.way(BY_VALLEY).clicks.get(0).pick);
		walk(r, MEADOW_TREE, 1);
		assertNull(r.way(MEADOW_TREE));
		walk(r, BY_NORTH, 6);
		house("Mushroom Meadow (North)", NOW + 1);
		walk(r, BY_NORTH, 4);
		walk(r, AFAR, 1);
		assertEquals("2 of 5 done", r.count());
		walk(r, CATHERBY, 6);
		patch("Catherby", "herb", "growing");
		walk(r, CATHERBY, 4);
		walk(r, PENDANT, 1);
		walk(r, BY_MEADOW, 6);
		assertEquals("Bird house: empty and refill (now)", text(r).get(0));
	}

	@Test
	public void theWayToTheIslandNamesTheMushtreeToTake()
	{
		SentRun r = island();
		walk(r, CATHERBY, 6);
		patch("Catherby", "herb", "growing");
		walk(r, CATHERBY, 4);
		assertEquals("Verdant Valley", r.stop().name);
		assertEquals("Digsite pendant: Fossil Island", r.way(CATHERBY).name);
		assertEquals("[Take the Magic Mushtree to Verdant Valley]", r.way(CATHERBY).steps.toString());
	}

	@Test
	public void leavingAPlaceUndoneGoesToWhatIsNearOrBackToTheOrder()
	{
		patch("Catherby", "herb", "ready");
		stand(new WorldPoint(3040, 3300, 0), 1); // near Falador's, which is last
		assertEquals("Falador", run.stop().name);
		stand(new WorldPoint(3300, 3200, 0), 1);
		assertEquals("Catherby", run.stop().name);
		stand(new WorldPoint(2690, 3380, 0), 1);
		assertEquals("Ardougne", run.stop().name);
	}

	@Test
	public void goesToTheSeedVaultFirstForWhatIsntInTheBank()
	{
		SentRun r = island();
		int turn = r.turn();
		r.bring(Collections.singletonList("Mahogany sapling"), "Bank first: take spade", "Take 3 mahogany saplings", false);
		assertTrue(r.banking());
		assertTrue(r.turn() != turn);
		assertEquals("Seed vault", r.stop().name);
		assertEquals(Arrays.asList("Bank first: take spade (now)", "Teleport: X", "Take 3 mahogany saplings"), text(r));
		assertEquals("Next: Catherby", r.after());
		assertEquals("Seed vault", r.rows().get(0).name);
		assertTrue(r.rows().get(0).now && !r.rows().get(1).now);
		walk(r, r.stop().place, 1);
		assertTrue(r.there());
		r.bring(Collections.singletonList("Mahogany sapling"), null, "Take 3 mahogany saplings", false);
		assertEquals(Collections.singletonList("Take 3 mahogany saplings (now)"), text(r));
		walk(r, PENDANT, 1); // off without them
		walk(r, HARDWOODS, 1);
		assertEquals("Fossil Island", r.stop().name);
		assertEquals("Not with you: mahogany sapling (now)", text(r).get(0));
		walk(r, AFAR, 1);
		assertEquals("Seed vault", r.stop().name);
		r.skip();
		assertFalse("Seed vault".equals(r.stop().name));
		r.bring(Collections.singletonList("Mahogany sapling"), null, "Take 3 mahogany saplings", false);
		assertFalse("Seed vault".equals(r.stop().name));
	}

	@Test
	public void theListShowsWhatIsDoneAndWhereTheyAre()
	{
		patch("Catherby", "herb", "ready");
		patch("Ardougne", "herb", "ready");
		stand(CATHERBY, 6);
		patch("Catherby", "herb", "growing");
		stand(CATHERBY, 4);
		run.skip();
		assertEquals(Arrays.asList("Catherby done", "Ardougne skipped", "Falador now"), run.rows().stream()
			.map(x -> x.name + (x.done ? " done" : "") + (x.skipped ? " skipped" : "") + (x.now ? " now" : "")).collect(Collectors.toList()));
		assertEquals("Catherby teleport. Herb: pick, then plant ranarr", run.rows().get(0).todo);
	}

	@Test
	public void teleportingStraightOutIsNotAVisit()
	{
		patch("Ardougne", "herb", "ready");
		stand(ARDOUGNE, 3);
		stand(new WorldPoint(3200, 3200, 0), 1);
		assertEquals("Catherby", run.stop().name);
		assertFalse(run.there());
	}

	@Test
	public void carriesOnAfterARestart()
	{
		run.skip();
		SentRun again = new SentRun("a1", "Herb run", run.stops);
		again.resume(run.saved());
		assertEquals(1, again.at());
		again.resume("other:111");
		again.resume("a1:11");
		again.resume("");
		again.resume(null);
		assertEquals(1, again.at());
		run.end();
		again.resume(run.saved());
		assertTrue(again.over());
	}

	private static SentRun herbsThenTrees()
	{
		return new SentRun("a1", "Herbs, then trees", Arrays.asList(
			stop("Catherby", CATHERBY, CAMELOT, "herb", "Herb: pick", "Herb run"),
			stop("Ardougne", ARDOUGNE, CLOAK, "herb", "Herb: pick", "Herb run"),
			stop("Falador", FALADOR, null, "tree", "Tree: check", "Tree run")));
	}

	private static final List<RouteSteps.Line> PICK = Collections.singletonList(new RouteSteps.Line("Pick", false, true));

	@Test
	public void saysOnceWhenAPartIsDone()
	{
		SentRun r = herbsThenTrees();
		assertEquals("RouteProgress(run=Herb run, place=Catherby, step=Pick, done=0, total=2)", r.progress(PICK).toString());
		assertEquals("0 of 3 done", r.count());
		r.skip();
		assertNull(r.partDone());
		assertEquals("Next: Tree run, Falador", r.after());
		r.skip();
		assertEquals("Herb run done. Next: Tree run, Falador.", r.partDone());
		assertNull(r.partDone());
		assertEquals("RouteProgress(run=Tree run, place=Falador, step=Pick, done=0, total=1)", r.progress(PICK).toString());
		SentRun again = herbsThenTrees();
		again.resume(r.saved());
		assertNull(again.partDone());
		r.skip();
		assertNull(r.partDone());
	}

	@Test
	public void aTreeDoneEarlyDoesNotEndTheHerbs()
	{
		SentRun r = herbsThenTrees();
		patch("Falador", "tree", "growing");
		for (int i = 0; i < 5; i++)
		{
			r.tick(FALADOR, FALADOR, farm, NOW);
		}
		assertEquals("Catherby", r.stop().name);
		assertEquals("Tree run done. Next: Herb run, Catherby.", r.partDone());
		r.skip();
		r.skip();
		assertTrue(r.over());
		assertNull(r.partDone());
	}

	@Test
	public void aSavedRunLeavesOutWhatIsStillGrowing()
	{
		patch("Catherby", "herb", "growing");
		patch("Ardougne", "herb", "dead");
		run.trim(farm, NOW);
		assertEquals("Ardougne", run.stop().name);
		assertEquals("0 of 2 done", run.count());
		run.skip();
		assertEquals("Falador", run.stop().name);
		SentRun again = new SentRun("a1", "Herb run", run.stops);
		assertTrue(again.resume(run.saved()));
		assertEquals("Falador", again.stop().name);
		patch("Ardougne", "herb", "growing");
		patch("Falador", "tree", "growing");
		again.trim(farm, NOW);
		assertTrue(again.over());
	}
}
