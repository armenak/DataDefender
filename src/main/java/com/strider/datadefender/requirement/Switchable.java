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

import java.util.Collection;
import java.util.List;

import jakarta.xml.bind.Unmarshaller;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlAttribute;
import jakarta.xml.bind.annotation.XmlList;
import jakarta.xml.bind.annotation.XmlTransient;

import lombok.Data;

/**
 * The enabled and disabled attributes of elements that can be switched on or
 * off, either in the file or by names passed with --enable and --disable.
 *
 * enabled is "true" (the default), "false", or space-separated names, any one
 * of which must be passed with --enable for the element to run.  disabled is
 * space-separated names, any one of which passed with --disable skips it.
 *
 * @author Zaahid Bateson
 */
@XmlTransient
@XmlAccessorType(XmlAccessType.NONE)
@Data
public abstract class Switchable {

    private static final String TRUE = "true";
    private static final String FALSE = "false";

    @XmlAttribute
    @XmlList
    private List<String> enabled;

    @XmlAttribute
    @XmlList
    private List<String> disabled;

    private boolean isBooleanEnabled() {
        return enabled.size() == 1 && (TRUE.equals(enabled.get(0)) || FALSE.equals(enabled.get(0)));
    }

    /**
     * Returns the names in enabled, or an empty list if it's unset, "true" or
     * "false".
     *
     * @return
     */
    public List<String> getEnableNames() {
        if (enabled == null || enabled.isEmpty() || isBooleanEnabled()) {
            return List.of();
        }
        return enabled;
    }

    public List<String> getDisableNames() {
        if (disabled == null) {
            return List.of();
        }
        return disabled;
    }

    /**
     * Returns true if the element should run with the passed --enable and
     * --disable names.
     *
     * @param enableNames
     * @param disableNames
     * @return
     */
    public boolean isActive(final Collection<String> enableNames, final Collection<String> disableNames) {
        if (getDisableNames().stream().anyMatch(disableNames::contains)) {
            return false;
        }
        if (enabled == null || enabled.isEmpty()) {
            return true;
        }
        if (isBooleanEnabled()) {
            return TRUE.equals(enabled.get(0));
        }
        return enabled.stream().anyMatch(enableNames::contains);
    }

    public void validateSwitches() throws RequirementException {
        if (enabled != null && enabled.size() > 1 && (enabled.contains(TRUE) || enabled.contains(FALSE))) {
            throw new RequirementException(
                "enabled=\"" + String.join(" ", enabled) + "\" can't mix true or false with names"
            );
        }
        if (disabled != null && (disabled.contains(TRUE) || disabled.contains(FALSE))) {
            throw new RequirementException(
                "disabled=\"" + String.join(" ", disabled) + "\" takes names passed with --disable,"
                + " use enabled=\"false\" to switch an element off"
            );
        }
    }

    public void afterUnmarshal(final Unmarshaller unmarshaller, final Object parent) throws RequirementException {
        validateSwitches();
    }
}
