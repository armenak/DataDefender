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

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * JAXB class for a table's &lt;delete&gt; elements, each removing the rows
 * matching its &lt;where&gt; clause and &lt;inclusions&gt; less any matching
 * its &lt;exclusions&gt;.
 *
 * An empty delete is rejected rather than treated as deleting every row, so
 * removing all rows needs an explicit all="true".
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@EqualsAndHashCode(callSuper = true)
public class Delete extends Switchable implements TableOperation {

    @XmlAttribute
    private boolean all;

    @XmlElement
    private String where;

    @XmlElementWrapper(name = "exclusions")
    @XmlElement(name = "exclude")
    private List<Exclude> exclusions;

    @XmlElementWrapper(name = "inclusions")
    @XmlElement(name = "include")
    private List<Include> inclusions;

    public boolean hasConditions() {
        return StringUtils.isNotBlank(where)
            || CollectionUtils.emptyIfNull(exclusions).stream().anyMatch(Match::hasConditions)
            || CollectionUtils.emptyIfNull(inclusions).stream().anyMatch(Match::hasConditions);
    }

    public void validate() throws RequirementException {
        if (all && hasConditions()) {
            throw new RequirementException(
                "A <delete> with all=\"true\" can't also have a <where>, <exclusions> or <inclusions>"
            );
        }
        if (!all && !hasConditions()) {
            throw new RequirementException(
                "A <delete> needs a <where>, <exclusions>, <inclusions>, or all=\"true\" to delete every row"
            );
        }
    }

    @Override
    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        super.afterUnmarshal(unmarshaller, parent);
        validate();
    }
}
