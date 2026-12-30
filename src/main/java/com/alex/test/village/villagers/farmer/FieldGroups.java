package com.alex.test.village.villagers.farmer;

import com.alex.test.village.villagers.farmer.FarmerPlanning.Point;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Sorts ground into fields, some spots at a time, so that a big one can take several ticks. Spots at most {@code side}
 * blocks off sideways and {@code height} up or down belong together. The groups and their spots come in the order the
 * hash set gives them: which field comes first settles ties elsewhere. No Minecraft in here.
 */
final class FieldGroups {
    private final int side, height;
    private final FieldBox left;
    private final Iterator<Point> firsts;
    private final ArrayDeque<Point> queue = new ArrayDeque<>();
    private final List<Set<Point>> groups = new ArrayList<>();
    private Set<Point> group;

    FieldGroups(Collection<Point> ground, int side, int height) {
        this.side = side;
        this.height = height;
        Set<Point> spots = new HashSet<>();
        for (Point spot : ground) spots.add(spot); // grown one by one: another size is another order
        left = FieldBox.around(spots);
        firsts = spots.iterator();
    }

    /** Sorts at most this many spots more. @return whether that was the last of it */
    boolean go(int spots) {
        for (int done = 0; done < spots; done++) {
            while (queue.isEmpty()) {
                if (!firsts.hasNext()) return true;
                Point first = firsts.next();
                if (!left.remove(first.x(), first.y(), first.z())) continue;
                group = new LinkedHashSet<>();
                groups.add(group);
                queue.add(first);
            }
            Point current = queue.removeFirst();
            group.add(current);
            for (int x = current.x() - side; x <= current.x() + side; x++) {
                for (int y = current.y() - height; y <= current.y() + height; y++) {
                    for (int z = current.z() - side; z <= current.z() + side; z++) {
                        if (left.remove(x, y, z)) queue.addLast(new Point(x, y, z));
                    }
                }
            }
        }
        return queue.isEmpty() && !firsts.hasNext();
    }

    /** The fields; whole only once {@link #go} said so. */
    List<Set<Point>> groups() {
        return groups;
    }
}
