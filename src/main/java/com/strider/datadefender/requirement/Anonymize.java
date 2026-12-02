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

import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * JAXB class for a table's &lt;anonymize&gt; element: the columns to
 * anonymize, limited to rows matching its where clause and exclusions.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class Anonymize extends Switchable implements TableOperation {

    @XmlElement
    private String where;

    @XmlElementWrapper(name = "exclusions")
    @XmlElement(name = "exclude")
    private List<Exclude> exclusions;

    @XmlElementWrapper(name = "inclusions")
    @XmlElement(name = "include")
    private List<Include> inclusions;

    @XmlElementWrapper(name = "columns")
    @XmlElement(name = "column")
    private List<Column> columns;

    public Anonymize(final List<Column> columns) {
        this.columns = columns;
    }

    public Anonymize(
        final String where,
        final List<Exclude> exclusions,
        final List<Include> inclusions,
        final List<Column> columns
    ) {
        this.where = where;
        this.exclusions = exclusions;
        this.inclusions = inclusions;
        this.columns = columns;
    }
}
