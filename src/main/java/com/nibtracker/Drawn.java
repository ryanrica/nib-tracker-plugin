package com.nibtracker;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.Function;

/** A box on the game screen kept as a picture until what's in it changes, since the game asks for it every frame. */
final class Drawn
{
	private BufferedImage picture;
	private Object[] of;

	/** Shows what {@code draw} draws, drawing it again only when one of {@code now} differs from last time. */
	Dimension show(Graphics2D g, Function<Graphics2D, Dimension> draw, Object... now)
	{
		if (picture == null || !Arrays.equals(of, now))
		{
			// Drawn once to nowhere for its size, then for real.
			Dimension d = on(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), g, draw);
			picture = new BufferedImage(d.width, d.height, BufferedImage.TYPE_INT_ARGB);
			on(picture, g, draw);
			of = now;
		}
		g.drawImage(picture, 0, 0, null);
		return new Dimension(picture.getWidth(), picture.getHeight());
	}

	private static Dimension on(BufferedImage image, Graphics2D like, Function<Graphics2D, Dimension> draw)
	{
		Graphics2D g = image.createGraphics();
		g.setRenderingHints(like.getRenderingHints());
		Dimension d = draw.apply(g);
		g.dispose();
		return d;
	}
}
