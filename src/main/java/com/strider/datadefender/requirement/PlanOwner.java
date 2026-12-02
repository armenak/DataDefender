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

import com.strider.datadefender.requirement.plan.Plan;

/**
 * An element that can hold a &lt;plan&gt; or &lt;plan-ref&gt;: a
 * &lt;column&gt;, or a &lt;path&gt; in a column's JSON.
 *
 * @author Zaahid Bateson
 */
public interface PlanOwner {

    /**
     * The type of the value the plan is passed and converts to.
     */
    Class<?> getType();

    /**
     * The plan under the element, or referenced by it, or null.
     */
    Plan getResolvedPlan();
}
