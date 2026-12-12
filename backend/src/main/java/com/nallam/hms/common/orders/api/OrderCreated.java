package com.nallam.hms.common.orders.api;

import com.nallam.hms.common.orders.api.OrderEnums.ItemKind;
import java.util.Set;

/** Lab, Services and Pharmacy pick up the lines of their kind. */
public record OrderCreated(long orderId, String orderNo, long patientId, Set<ItemKind> kinds) {}
