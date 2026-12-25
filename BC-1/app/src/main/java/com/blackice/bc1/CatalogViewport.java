package com.blackice.bc1;

/** Geometry shared by search, drawer resizing and a recreated catalog. */
final class CatalogViewport {
    private CatalogViewport() {}

    /** Keep the first row intact whenever the player and fixed controls leave room. */
    static int top(int preferred,int minimum,int height,int required){
        return Math.max(minimum,Math.min(preferred,height-required));
    }

    /** A transient clamp during layout must not replace a later reachable scroll target. */
    static int scrollTarget(int requested,int applied,int current){
        return current==applied&&applied<requested?requested:current;
    }
}
