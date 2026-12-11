package com.eveassist.inventory.internal;

/**
 * Whether an item is assembled or packaged, as ESI's {@code is_singleton} says: assembled is a single item that has been
 * unpackaged, such as a ship or a container, and packaged is a stack.
 */
enum Packaging {
    ASSEMBLED, PACKAGED
}
