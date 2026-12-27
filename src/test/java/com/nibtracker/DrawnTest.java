package com.nibtracker;

import static org.junit.Assert.assertEquals;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.function.Function;
import org.junit.Test;

public class DrawnTest
{
	private int times;

	private Dimension box(Graphics2D g)
	{
		times++;
		g.setColor(new Color(0, 0, 0, 150));
		g.fillRoundRect(0, 0, 40, 30, 5, 5);
		return new Dimension(40, 30);
	}

	private static int[] frame(Function<Graphics2D, Dimension> show)
	{
		BufferedImage screen = new BufferedImage(60, 60, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = screen.createGraphics();
		g.setColor(Color.ORANGE);
		g.fillRect(0, 0, 60, 60);
		assertEquals(new Dimension(40, 30), show.apply(g));
		g.dispose();
		return screen.getRGB(0, 0, 60, 60, null, 0, 60);
	}

	@Test
	public void drawsAgainOnlyWhenSomethingChanged()
	{
		Drawn drawn = new Drawn();
		int[] first = frame(g -> drawn.show(g, this::box, "a", 20));
		int once = times;
		int[] second = frame(g -> drawn.show(g, this::box, "a", 20));
		assertEquals(once, times);
		frame(g -> drawn.show(g, this::box, "a", 24));
		assertEquals(2 * once, times);
		int[] straight = frame(this::box);
		for (int i = 0; i < straight.length; i++)
		{
			assertEquals(first[i], second[i]);
			for (int bits = 0; bits < 32; bits += 8)
			{
				assertEquals((straight[i] >> bits) & 255, (first[i] >> bits) & 255, 1);
			}
		}
	}
}
