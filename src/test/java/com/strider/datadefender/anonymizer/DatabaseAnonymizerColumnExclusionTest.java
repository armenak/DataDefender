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

import com.strider.datadefender.requirement.Column;
import com.strider.datadefender.requirement.Exclude;
import com.strider.datadefender.requirement.Include;

import java.sql.ResultSet;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Tests a column's exclusions and inclusions.
 *
 * @author Zaahid Bateson
 */
@ExtendWith(MockitoExtension.class)
public class DatabaseAnonymizerColumnExclusionTest {

    @Mock
    private ResultSet row;

    private final DatabaseAnonymizer anonymizer = new DatabaseAnonymizer(null, null, 100, null, null);

    private static Column column(final List<Exclude> exclusions, final List<Include> inclusions) {
        final Column column = new Column("email");
        column.setExclusions(exclusions);
        column.setInclusions(inclusions);
        return column;
    }

    @Test
    public void testInExcludesListedValues() throws Exception {
        final Exclude exc = new Exclude();
        exc.setIn("a@example.com,b@example.com");
        final Column column = column(List.of(exc), null);

        when(row.getString("email")).thenReturn("b@example.com");
        assertTrue(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("c@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testInOnAnotherColumn() throws Exception {
        final Exclude exc = new Exclude();
        exc.setName("username");
        exc.setIn("admin|root");
        exc.setInSeparator("|");
        final Column column = column(List.of(exc), null);

        when(row.getString("email")).thenReturn("a@example.com");
        when(row.getString("username")).thenReturn("root");
        assertTrue(anonymizer.isExcludedColumn(row, column));

        when(row.getString("username")).thenReturn("alice");
        assertFalse(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testInclusionsRequireAMatch() throws Exception {
        final Include in = new Include();
        in.setIn("a@example.com");
        final Include equals = new Include();
        equals.setEquals("b@example.com");
        final Column column = column(null, List.of(in, equals));

        when(row.getString("email")).thenReturn("a@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("b@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("c@example.com");
        assertTrue(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testExclusionWinsOverInclusion() throws Exception {
        final Exclude exc = new Exclude();
        exc.setEquals("a@example.com");
        final Include inc = new Include();
        inc.setLike("%@example.com");
        final Column column = column(List.of(exc), List.of(inc));

        when(row.getString("email")).thenReturn("a@example.com");
        assertTrue(anonymizer.isExcludedColumn(row, column));

        when(row.getString("email")).thenReturn("b@example.com");
        assertFalse(anonymizer.isExcludedColumn(row, column));
    }

    @Test
    public void testLikeOnNullValue() throws Exception {
        final Exclude exc = new Exclude();
        exc.setName("username");
        exc.setLike("admin%");
        final Column column = column(List.of(exc), null);

        when(row.getString("email")).thenReturn("a@example.com");
        when(row.getString("username")).thenReturn(null);
        assertFalse(anonymizer.isExcludedColumn(row, column));
    }
}
