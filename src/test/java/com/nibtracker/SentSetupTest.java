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
	private String active;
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

	@Test
	public void isATabInTheBankThatOpensOnceAndStays()
	{
		assertTrue(setup.show("Vorkath Ranged", cells(0, 11864, 3, 385)));
		assertEquals(Arrays.asList("save nib tracker [11864, -1, -1, 385] 11864", "register nib tracker"), did);
		assertEquals(Arrays.asList("herbs", "nib tracker"), tabs);
		openBank();
		assertEquals("nib tracker", active);
		closeBank();
		openBank();
		assertEquals(null, active); // Bank Tags has it from here
		assertEquals(Arrays.asList("herbs", "nib tracker"), tabs);
	}

	@Test
	public void theNextSetupTakesTheTabOver()
	{
		setup.show("Vorkath Ranged", cells(0, 11864));
		setup.show("Zulrah Magic", cells(0, 21018, 16, 12899));
		assertEquals(Arrays.asList("herbs", "nib tracker"), tabs);
		assertTrue(did.toString(), did.get(2).startsWith("save nib tracker [21018,"));
		assertTrue(did.toString(), did.get(2).endsWith(" 12899")); // the weapon is its picture
	}

	@Test
	public void eachSetupCanHaveATabOfItsOwn()
	{
		sentTabs = NibTrackerConfig.SentTabs.EACH;
		setup.show("Vorkath Ranged", cells(0, 11864));
		setup.show("Zulrah: <Magic>, 2/2", cells(0, 21018));
		setup.show("vorkath ranged", cells(0, 11864));
		assertEquals(Arrays.asList("herbs", "nib vorkath ranged", "nib zulrah magic 22"), tabs);
		openBank();
		assertEquals("nib vorkath ranged", active);
	}

	@Test
	public void aTabMadeWithTheBankOpenJoinsTheListAsItCloses()
	{
		bankOpen = true;
		setup.show("vorkath", cells(0, 11864));
		assertEquals(SentSetup.ONE, active);
		assertEquals(Arrays.asList("herbs"), tabs);
		tabs = new ArrayList<>(Arrays.asList("herbs", "runes")); // Bank Tags saves its own list meanwhile
		closeBank();
		assertEquals(Arrays.asList("herbs", "runes", "nib tracker"), tabs);
	}

	@Test
	public void aTabThePlayerDeletedStaysDeleted()
	{
		setup.show("vorkath", cells(0, 11864));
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
		setup.show("vorkath", cells(0, 11864));
		active = null;
		setup.open();
		assertEquals(SentSetup.ONE, active);
		closeBank();
		setup.open();
		assertEquals(null, active);
		openBank();
		assertEquals(SentSetup.ONE, active);
	}

	@Test
	public void waitsWhileBankTagsIsOff()
	{
		bankTags = false;
		bankOpen = true;
		assertFalse(setup.show("vorkath", cells(0, 11864)));
		assertEquals(null, active);
		bankTags = true;
		setup.bankOpened();
		assertEquals(SentSetup.ONE, active);
	}

	@Test
	public void switchingOffLeavesTheTabToThePlayer()
	{
		setup.show("vorkath", cells(0, 11864));
		setup.clear();
		setup.stop();
		openBank();
		assertEquals(null, active);
		assertEquals(Arrays.asList("herbs", "nib tracker"), tabs);
		assertEquals("unregister nib tracker", did.get(did.size() - 1));
	}

	@Test
	public void looksAfterItsTabsFromAnotherDay()
	{
		tabs = Arrays.asList("herbs", "nib tracker", "nib zulrah magic", "nibbles");
		setup.start();
		assertEquals(Arrays.asList("register nib tracker", "register nib zulrah magic"), did);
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
