/**
 * Platform (layer 0): sign-in, users, roles, audit, settings, numbers, business date,
 * notifications, files and messaging. Depends on no other module; every module may use its {@code
 * api} package.
 */
@ApplicationModule(
    displayName = "Platform",
    allowedDependencies = {})
package com.nallam.hms.platform;

import org.springframework.modulith.ApplicationModule;
