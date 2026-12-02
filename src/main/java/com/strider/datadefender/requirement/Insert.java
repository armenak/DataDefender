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
package com.strider.datadefender.requirement;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlValue;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * JAXB class for a table's &lt;insert&gt; elements, each inserting the
 * literal rows listed under it.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@NoArgsConstructor
public class Insert implements TableOperation {

    @XmlAccessorType(XmlAccessType.NONE)
    @Data
    @NoArgsConstructor
    public static class Row {

        @XmlElement(name = "value")
        private List<Value> values = new ArrayList<>();

        public Row(final List<Value> values) {
            this.values = values;
        }

        public List<String> getColumnNames() {
            return values.stream().map(Value::getColumn).collect(Collectors.toList());
        }

        public void validate() throws RequirementException {
            final Set<String> seen = new HashSet<>();
            for (final Value value : values) {
                if (!seen.add(value.getColumn())) {
                    throw new RequirementException(
                        "An <insert> <row> has more than one <value> for column " + value.getColumn()
                    );
                }
            }
        }

        public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
            validate();
        }
    }

    @XmlAccessorType(XmlAccessType.NONE)
    @Data
    @NoArgsConstructor
    public static class Value {

        @XmlAttribute
        private String column;

        @XmlAttribute(name = "null")
        private boolean nullValue;

        @XmlValue
        private String text;

        public Value(final String column, final String text) {
            this.column = column;
            this.text = text;
        }

        /**
         * Returns the value to insert: null if null="true", otherwise the
         * element's content (empty for an empty element).
         *
         * @return
         */
        public String getInsertValue() {
            if (nullValue) {
                return null;
            }
            return text == null ? "" : text;
        }

        public void validate() throws RequirementException {
            if (nullValue && text != null && !text.isEmpty()) {
                throw new RequirementException(
                    "An <insert> <value> for column " + column + " can't have null=\"true\" and content"
                );
            }
        }

        public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
            validate();
        }
    }

    @XmlElement(name = "row")
    private List<Row> rows = new ArrayList<>();

    public Insert(final List<Row> rows) {
        this.rows = rows;
    }

    /**
     * Returns the distinct column names used across all rows, in the order
     * they first appear.
     *
     * @return
     */
    public List<String> getColumnNames() {
        return rows.stream()
            .flatMap((r) -> r.getColumnNames().stream())
            .distinct()
            .collect(Collectors.toList());
    }
}
