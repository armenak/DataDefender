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
import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * JAXB class for &lt;exclude&gt; elements.  A row (or column value) matching
 * any exclusion is not processed.
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@EqualsAndHashCode(callSuper = true)
@NoArgsConstructor
public class Exclude extends Match {

    /*
     * Version 2.0 expresses inclusions as not-* attributes on an exclude.
     * They're moved into Include objects after unmarshalling (see
     * moveV2Inclusions) and aren't otherwise used.
     */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlAttribute(name = "not-equals")
    private String v2NotEquals;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlAttribute(name = "not-like")
    private String v2NotLike;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    @XmlAttribute(name = "not-in")
    private String v2NotIn;

    /**
     * Excludes empty strings and nulls, for skip-empty columns.
     */
    Exclude(boolean ignoreEmpty) {
        if (ignoreEmpty) {
            setEquals("");
            setMatchNull(true);
        }
    }

    /**
     * Removes version 2.0 not-* attributes from the passed exclusions and
     * returns them as equivalent inclusions.
     *
     * @param exclusions
     * @return the inclusions, or null if there aren't any
     */
    static List<Include> moveV2Inclusions(final List<Exclude> exclusions) {
        final List<Include> inclusions = new ArrayList<>();
        for (final Exclude exc : CollectionUtils.emptyIfNull(exclusions)) {
            if (exc.v2NotEquals != null) {
                final Include inc = exc.newV2Include();
                inc.setEquals(exc.v2NotEquals);
                inclusions.add(inc);
            }
            if (StringUtils.isNotEmpty(exc.v2NotLike)) {
                final Include inc = exc.newV2Include();
                inc.setLike(exc.v2NotLike);
                inclusions.add(inc);
            }
            if (StringUtils.isNotBlank(exc.v2NotIn)) {
                final Include inc = exc.newV2Include();
                inc.setIn(exc.v2NotIn);
                inc.setInSeparator(exc.getInSeparator());
                inclusions.add(inc);
            }
            exc.v2NotEquals = null;
            exc.v2NotLike = null;
            exc.v2NotIn = null;
        }
        return inclusions.isEmpty() ? null : inclusions;
    }

    private Include newV2Include() {
        final Include inc = new Include();
        inc.setName(getName());
        return inc;
    }
}
