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

import com.strider.datadefender.utils.LikeMatcher;

import java.util.Arrays;
import java.util.List;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlTransient;

import org.apache.commons.lang3.StringUtils;

import lombok.Data;

/**
 * Value conditions shared by &lt;exclude&gt; and &lt;include&gt; elements.  An
 * element matches a value if any one of its conditions does.
 *
 * The name attribute is the column whose value is tested.  It's optional
 * under a &lt;column&gt;, where it defaults to that column; naming another
 * column there requires it to be a key or a column elsewhere in the table
 * definition, since only those are selected.
 *
 * Matching under a &lt;column&gt; is done in Java rather than SQL, so it may
 * differ from the database, e.g. = comparisons are always case sensitive.
 *
 * @author Zaahid Bateson
 */
@XmlTransient
@XmlAccessorType(XmlAccessType.NONE)
@Data
public abstract class Match {

    @XmlAttribute
    private String name;

    /**
     * An empty value matches empty strings.
     */
    @XmlAttribute
    private String equals;

    /**
     * An SQL LIKE pattern.
     */
    @XmlAttribute
    private String like;

    @XmlAttribute(name = "null")
    private boolean matchNull;

    @XmlAttribute
    private String in;

    @XmlAttribute(name = "in-separator")
    private String inSeparator = ",";

    /**
     * Splits the in attribute by inSeparator.
     *
     * @return
     */
    public List<String> getInList() {
        return splitList(in);
    }

    protected List<String> splitList(final String value) {
        if (StringUtils.isBlank(value)) {
            return List.of();
        }
        return Arrays.asList(StringUtils.splitByWholeSeparator(value, inSeparator));
    }

    public boolean hasConditions() {
        return matchNull || equals != null || StringUtils.isNotEmpty(like)
            || StringUtils.isNotBlank(in);
    }

    /**
     * Returns true if the passed column value meets any of the conditions.
     *
     * @param value
     * @return
     */
    public boolean matches(final String value) {
        if (value == null) {
            return matchNull;
        }
        if (equals != null && equals.equals(value)) {
            return true;
        }
        if (StringUtils.isNotEmpty(like) && new LikeMatcher(like).matches(value)) {
            return true;
        }
        return getInList().contains(value);
    }
}
