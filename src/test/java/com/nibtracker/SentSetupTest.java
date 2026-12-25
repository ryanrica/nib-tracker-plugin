package com.nibtracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.runelite.client.plugins.banktags.BankTag;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.tabs.Layout;
import org.junit.Test;

/** A gear setup sent from the website, kept as a tag tab in the bank by RuneLite's Bank Tags plugin. */
public class SentSetupTest
{
	private final List<String> did = new ArrayList<>();
	private boolean bankOpen;
	private boolean bankTags = true;
	private String active, mine = "", last = "";
	private final List<String> tagged = new ArrayList<>();
	private List<String> tabs = new ArrayList<>(Arrays.asList("herbs"));
	private NibTrackerConfig.SentTabs sentTabs = NibTrackerConfig.SentTabs.ONE;

	private final BankTagsService service = new BankTagsService()
	{
		@Override
		public void openBankTag(String tag, int options)
		{
			did.add("open " + tag);
			active = tag;
		}

		@Override
		public void closeBankTag()
		{
			did.add("close");
			active = null;
		}

		@Override
		public String getActiveTag()
		{
			return active;
		}

		@Override
		public BankTag getActiveBankTag()
		{
			return null;
		}

		@Override
		public Layout getActiveLayout()
		{
			return null;
		}
	};

	private final SentSetup setup = new SentSetup(null, null, service, null, null, null, null, new NibTrackerConfig()
	{
		@Override
		public SentTabs sentTabs()
		{
			return sentTabs;
		}

		@Override
		public String sentTabNames()
		{
			return mine;
		}

		@Override
		public void sentTabNames(String names)
		{
			mine = names;
		}

		@Override
		public String sentTab()
		{
			return last;
		}

		@Override
		public void sentTab(String name)
		{
			last = name;
		}
	})
	{
		@Override
		boolean bankOpen()
		{
			return bankOpen;
		}

		@Override
		boolean bankTagsOn()
		{
			return bankTags;
		}

		@Override
		void save(Layout l, int icon)
		{
			did.add("save " + l.getTag() + " " + Arrays.toString(l.getLayout()) + " " + icon);
		}

		@Override
		void remove(String tab)
		{
			did.add("remove " + tab);
		}

		@Override
		boolean taken(String tab)
		{
			return tabs.contains(tab) || tagged.contains(tab);
		}

		@Override
		List<String> tabs()
		{
			return tabs;
		}

		@Override
		void saveTabs(List<String> t)
		{
			tabs = t;
		}

		@Override
		void registerVersions(String tab)
		{
			did.add("register " + tab);
		}

		@Override
		void unregister(String tab)
		{
			did.add("unregister " + tab);
		}
	};

	private static Map<Integer, Integer> cells(int... v)
	{
		Map<Integer, Integer> m = new TreeMap<>();
		for (int i = 0; i < v.length; i += 2)
		{
			m.put(v[i], v[i + 1]);
		}
		return m;
	}

	private void openBank()
	{
		bankOpen = true;
		setup.bankOpened();
	}

	private void closeBank()
	{
		bankOpen = false;
		active = null;
		setup.bankClosed();
	}

	private static Map<Integer, Integer> gear()
	{
		return cells(0, 11864, 16, 9185);
	}

	@Test
	public void isATabNamedAfterTheBossThatOpensOnceAndStays()
	{
		assertTrue(setup.show("Vorkath", 21992, cells(0, 11864, 3, 385)));
		assertEquals(Arrays.asList("save vorkath [11864, -1, -1, 385] 21992", "register vorkath"), did);
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		openBank();
		assertEquals("vorkath", active);
		closeBank();
		openBank();
		assertEquals(null, active); // Bank Tags has it from here
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
	}

	@Test
	public void theWeaponIsItsPictureWhenThereIsNoPet()
	{
		setup.show("Vorkath", 0, gear());
		assertTrue(did.toString(), did.get(0).endsWith(" 9185"));
	}

	@Test
	public void theNextBossTakesTheTabsPlace()
	{
		setup.show("Vorkath", 1, gear());
		tabs = new ArrayList<>(Arrays.asList("vorkath", "herbs")); // the player moved it to the top
		setup.show("Zulrah", 2, gear());
		assertEquals(Arrays.asList("zulrah", "herbs"), tabs);
		assertTrue(did.toString(), did.containsAll(Arrays.asList("unregister vorkath", "remove vorkath")));
		openBank();
		assertEquals("zulrah", active);
	}

	@Test
	public void sendingTheSameBossAgainKeepsItsTab()
	{
		setup.show("Vorkath", 1, gear());
		setup.show("Vorkath", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertFalse(did.toString(), did.contains("remove vorkath"));
	}

	@Test
	public void neverWritesToATabOfThePlayersOwn()
	{
		tabs = new ArrayList<>(Arrays.asList("herbs", "vorkath"));
		tagged.add("zulrah"); // tagged items, with no tab
		setup.show("Vorkath", 1, gear());
		assertEquals("vorkath nib", setup.tab());
		assertEquals(Arrays.asList("herbs", "vorkath", "vorkath nib"), tabs);
		setup.show("Zulrah", 2, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah nib"), tabs);
		assertTrue(did.toString(), did.stream().noneMatch(d -> d.equals("remove vorkath") || d.startsWith("save vorkath [") || d.startsWith("save zulrah [")));
	}

	@Test
	public void aTabDeletedAndMadeAgainByThePlayerIsTheirs()
	{
		setup.show("Vorkath", 1, gear());
		tabs = new ArrayList<>(Arrays.asList("herbs"));
		setup.show("Zulrah", 1, gear());
		assertFalse(did.toString(), did.contains("remove vorkath"));
		tabs.add("vorkath");
		setup.show("Vorkath", 1, gear());
		assertEquals("vorkath nib", setup.tab());
	}

	@Test
	public void eachBossCanHaveATabOfItsOwn()
	{
		sentTabs = NibTrackerConfig.SentTabs.EACH;
		setup.show("Vorkath", 1, gear());
		setup.show("Zulrah: <Magic>, 2/2", 1, gear());
		setup.show("vorkath", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah magic 22"), tabs);
		openBank();
		assertEquals("vorkath", active);
		closeBank();
		sentTabs = NibTrackerConfig.SentTabs.ONE; // the tabs made one a boss stay
		setup.show("Barrows", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah magic 22", "barrows"), tabs);
		setup.show("Hydra", 1, gear());
		assertEquals(Arrays.asList("herbs", "vorkath", "zulrah magic 22", "hydra"), tabs);
	}

	@Test
	public void changesMadeWithTheBankOpenJoinTheListAsItCloses()
	{
		setup.show("Vorkath", 1, gear());
		bankOpen = true;
		setup.show("Zulrah", 1, gear());
		setup.show("Hydra", 1, gear());
		assertEquals("hydra", active);
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertFalse(did.toString(), did.contains("remove vorkath"));
		tabs = new ArrayList<>(Arrays.asList("vorkath", "herbs", "runes")); // Bank Tags saves its own list meanwhile
		closeBank();
		assertEquals(Arrays.asList("hydra", "herbs", "runes"), tabs);
		assertTrue(did.toString(), did.containsAll(Arrays.asList("remove vorkath", "remove zulrah")));
	}

	@Test
	public void backToTheSameBossWithTheBankOpenKeepsIt()
	{
		setup.show("Vorkath", 1, gear());
		bankOpen = true;
		setup.show("Zulrah", 1, gear());
		setup.show("Vorkath", 1, gear());
		closeBank();
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertFalse(did.toString(), did.contains("remove vorkath"));
	}

	@Test
	public void aTabThePlayerDeletedStaysDeleted()
	{
		setup.show("vorkath", 1, gear());
		openBank();
		tabs = new ArrayList<>(Arrays.asList("herbs"));
		closeBank();
		openBank();
		assertEquals(Arrays.asList("herbs"), tabs);
	}

	@Test
	public void opensAgainFromThePanel()
	{
		bankOpen = true;
		setup.show("vorkath", 1, gear());
		active = null;
		setup.open();
		assertEquals("vorkath", active);
		closeBank();
		setup.open();
		assertEquals(null, active);
		openBank();
		assertEquals("vorkath", active);
	}

	@Test
	public void waitsWhileBankTagsIsOff()
	{
		bankTags = false;
		bankOpen = true;
		assertFalse(setup.show("vorkath", 1, gear()));
		assertEquals(null, active);
		bankTags = true;
		setup.bankOpened();
		assertEquals("vorkath", active);
	}

	@Test
	public void switchingOffLeavesTheTabToThePlayer()
	{
		setup.show("vorkath", 1, gear());
		setup.clear();
		setup.stop();
		openBank();
		assertEquals(null, active);
		assertEquals(Arrays.asList("herbs", "vorkath"), tabs);
		assertEquals("unregister vorkath", did.get(did.size() - 1));
	}

	@Test
	public void looksAfterItsTabsFromAnotherDay()
	{
		mine = "vorkath,zulrah,hydra";
		tabs = new ArrayList<>(Arrays.asList("herbs", "vorkath", "zulrah", "barrows"));
		setup.start();
		assertEquals(Arrays.asList("register vorkath", "register zulrah"), did);
	}

	@Test
	public void oneOtherVersionStandsInForAnItemThatIsNotInTheBank()
	{
		List<Integer> wanted = Arrays.asList(2434, 385); // Prayer potion(4), shark
		List<Integer> bank = new ArrayList<>(Arrays.asList(139, 141, 385));
		assertTrue(SentSetup.standsIn(139, wanted, this::versions, bank::contains)); // Prayer potion(3), with no (4) banked
		assertFalse(SentSetup.standsIn(141, wanted, this::versions, bank::contains));
		assertFalse(SentSetup.standsIn(995, wanted, this::versions, bank::contains));
		bank.add(2434);
		assertFalse(SentSetup.standsIn(139, wanted, this::versions, bank::contains));
	}

	private Collection<Integer> versions(int id)
	{
		return id == 2434 ? Arrays.asList(2434, 139, 141, 143) : Collections.singletonList(id);
	}
}
