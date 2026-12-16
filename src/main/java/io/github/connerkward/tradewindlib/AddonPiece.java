package io.github.connerkward.tradewindlib;

/**
 * Marker for the structure pieces of a village add-on (windmill, water wheel, drawbridge, harbor docks) that handle a razed town themselves
 * (MM-D538): the razed-village overlay keeps them in the start but does not run its raze pass over their boxes, because the add-on is already
 * built as a ruin of itself (a template through {@link RuinProcessor}) or, with its mod's flag off, stays intact on purpose.
 */
public interface AddonPiece {}
