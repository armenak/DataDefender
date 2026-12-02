/*
 * Copyright 2014, Armenak Grigoryan, and individual contributors as indicated
 * by the @authors tag. See the copyright.txt in the distribution for a
 * full listing of individual contributors.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 */
package com.strider.datadefender.anonymizer;

import java.util.List;

/**
 * Plan function for tests returning a set sequence of values, repeating once
 * it runs out.
 *
 * @author Zaahid Bateson
 */
public class UniqueTestValues {

    private static List<String> values = List.of();
    private static int index;

    public static void set(final List<String> next) {
        values = next;
        index = 0;
    }

    public static String next() {
        return values.get(index++ % values.size());
    }
}
