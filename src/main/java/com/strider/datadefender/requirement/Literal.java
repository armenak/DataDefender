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

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlValue;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * JAXB class for a &lt;value&gt; element holding a literal value, or NULL
 * with null="true".
 *
 * @author Zaahid Bateson
 */
@XmlAccessorType(XmlAccessType.NONE)
@Data
@NoArgsConstructor
public class Literal {

    @XmlAttribute(name = "null")
    private boolean nullValue;

    @XmlValue
    private String text;

    public Literal(final String text) {
        this.text = text;
    }

    /**
     * Returns null if null="true", otherwise the element's content (empty for
     * an empty element).
     *
     * @return
     */
    public String getLiteralValue() {
        if (nullValue) {
            return null;
        }
        return text == null ? "" : text;
    }

    public void validate() throws RequirementException {
        if (nullValue && text != null && !text.isEmpty()) {
            throw new RequirementException(
                "A <value> can't have null=\"true\" and content: " + text
            );
        }
    }

    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        validate();
    }
}
