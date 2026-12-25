package dev.blizzardmod.crosshair;

import com.mojang.blaze3d.platform.NativeImage;
import dev.blizzardmod.BlizzardMod;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * A black border around a crosshair shape. It is measured in screen pixels, not interface pixels, so that it is
 * equally thick on every side at any interface scale. It leaves out the shape itself, which would otherwise
 * look darker when it is translucent.
 */
final class CrosshairOutline {
    private record Key(CrosshairShape shape, int size, int thickness) {
    }

    /** In screen pixels, from the top left corner of the crosshair. */
    private record Rect(int left, int top, int right, int bottom) {
    }

    private static Key cachedKey;
    private static List<Rect> cachedRects = List.of();

    private CrosshairOutline() {
    }

    static void draw(GuiGraphicsExtractor graphics, CrosshairShape shape, int x, int y, int size, int thickness,
            int alpha) {
        int scale = Minecraft.getInstance().getWindow().getGuiScale();
        Key key = new Key(shape, size * scale, thickness);
        if (!key.equals(cachedKey)) {
            cachedRects = compute(key);
            cachedKey = key;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(1f / scale, 1f / scale);
        for (Rect rect : cachedRects) {
            graphics.fill(rect.left, rect.top, rect.right, rect.bottom, alpha << 24);
        }
        graphics.pose().popMatrix();
    }

    private static List<Rect> compute(Key key) {
        int thickness = key.thickness;
        int size = key.size + 2 * thickness;
        boolean[][] shape = new boolean[size][size];
        try (InputStream stream = Minecraft.getInstance().getResourceManager()
                .open(key.shape.sprite().withPath(path -> "textures/gui/sprites/" + path + ".png"));
                NativeImage image = NativeImage.read(stream)) {
            for (int y = 0; y < key.size; y++) {
                for (int x = 0; x < key.size; x++) {
                    int pixel = image.getPixel(x * image.getWidth() / key.size, y * image.getHeight() / key.size);
                    shape[y + thickness][x + thickness] = pixel >>> 24 != 0;
                }
            }
        } catch (IOException e) {
            BlizzardMod.LOGGER.warn("Could not read the crosshair {} to outline it", key.shape.id(), e);
            return List.of();
        }

        boolean[][] outline = new boolean[size][size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                outline[y][x] = !shape[y][x] && isNear(shape, x, y, thickness);
            }
        }
        return toRects(outline, thickness);
    }

    private static boolean isNear(boolean[][] shape, int x, int y, int distance) {
        int last = shape.length - 1;
        for (int j = Math.max(0, y - distance); j <= Math.min(last, y + distance); j++) {
            for (int i = Math.max(0, x - distance); i <= Math.min(last, x + distance); i++) {
                if (shape[j][i]) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Covers the marked pixels with rectangles that do not overlap, taking each one as wide and then as tall as it goes. */
    private static List<Rect> toRects(boolean[][] marked, int offset) {
        List<Rect> rects = new ArrayList<>();
        int size = marked.length;
        for (int top = 0; top < size; top++) {
            for (int left = 0; left < size; left++) {
                if (!marked[top][left]) {
                    continue;
                }
                int right = left;
                while (right < size && marked[top][right]) {
                    right++;
                }
                int bottom = top;
                while (bottom < size && isFull(marked[bottom], left, right)) {
                    Arrays.fill(marked[bottom], left, right, false);
                    bottom++;
                }
                rects.add(new Rect(left - offset, top - offset, right - offset, bottom - offset));
            }
        }
        return List.copyOf(rects);
    }

    private static boolean isFull(boolean[] row, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!row[i]) {
                return false;
            }
        }
        return true;
    }
}
