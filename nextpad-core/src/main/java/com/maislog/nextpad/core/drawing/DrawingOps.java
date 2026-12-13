package com.maislog.nextpad.core.drawing;

import com.maislog.nextpad.core.drawing.DrawingData.Shape;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Stacking order and grouping on a drawing's shape list. The list order is the paint order:
 * the last shape is on top. All methods return new lists and leave their input unchanged.
 */
public final class DrawingOps {

    private DrawingOps() {
    }

    /** The given ids plus every shape that shares a group with one of them. */
    public static Set<String> expandToGroups(List<Shape> shapes, Collection<String> ids) {
        Set<String> groups = new LinkedHashSet<>();
        for (Shape s : shapes) {
            if (ids.contains(s.id()) && s.groupId() != null) {
                groups.add(s.groupId());
            }
        }
        Set<String> result = new LinkedHashSet<>();
        for (Shape s : shapes) {
            if (ids.contains(s.id()) || (s.groupId() != null && groups.contains(s.groupId()))) {
                result.add(s.id());
            }
        }
        return result;
    }

    /** Moves the selected shapes above all others, keeping their relative order. */
    public static List<Shape> bringToFront(List<Shape> shapes, Collection<String> ids) {
        List<Shape> rest = new ArrayList<>();
        List<Shape> moved = new ArrayList<>();
        for (Shape s : shapes) {
            (ids.contains(s.id()) ? moved : rest).add(s);
        }
        rest.addAll(moved);
        return rest;
    }

    /** Moves the selected shapes below all others, keeping their relative order. */
    public static List<Shape> sendToBack(List<Shape> shapes, Collection<String> ids) {
        List<Shape> moved = new ArrayList<>();
        List<Shape> rest = new ArrayList<>();
        for (Shape s : shapes) {
            (ids.contains(s.id()) ? moved : rest).add(s);
        }
        moved.addAll(rest);
        return moved;
    }

    /** Moves each selected shape one step up, past the next unselected shape. */
    public static List<Shape> bringForward(List<Shape> shapes, Collection<String> ids) {
        List<Shape> list = new ArrayList<>(shapes);
        for (int i = list.size() - 2; i >= 0; i--) {
            if (ids.contains(list.get(i).id()) && !ids.contains(list.get(i + 1).id())) {
                Collections.swap(list, i, i + 1);
            }
        }
        return list;
    }

    /** Moves each selected shape one step down, below the previous unselected shape. */
    public static List<Shape> sendBackward(List<Shape> shapes, Collection<String> ids) {
        List<Shape> list = new ArrayList<>(shapes);
        for (int i = 1; i < list.size(); i++) {
            if (ids.contains(list.get(i).id()) && !ids.contains(list.get(i - 1).id())) {
                Collections.swap(list, i, i - 1);
            }
        }
        return list;
    }

    /** Puts the selected shapes (and the groups they belong to) into one new group. */
    public static List<Shape> group(List<Shape> shapes, Collection<String> ids) {
        Set<String> members = expandToGroups(shapes, ids);
        if (members.size() < 2) {
            return List.copyOf(shapes);
        }
        String groupId = "g" + DrawingData.newId();
        List<Shape> result = new ArrayList<>(shapes.size());
        for (Shape s : shapes) {
            result.add(members.contains(s.id()) ? s.withGroup(groupId) : s);
        }
        return result;
    }

    /** Removes the selected shapes (and their whole groups) from their groups. */
    public static List<Shape> ungroup(List<Shape> shapes, Collection<String> ids) {
        Set<String> members = expandToGroups(shapes, ids);
        List<Shape> result = new ArrayList<>(shapes.size());
        for (Shape s : shapes) {
            result.add(members.contains(s.id()) ? s.withGroup(null) : s);
        }
        return result;
    }
}
