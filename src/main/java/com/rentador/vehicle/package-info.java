/**
 * Vehicle module: the fleet — physical cars, their classification, status, and location.
 * Exposes {@link com.rentador.vehicle.VehicleService} and a {@link com.rentador.vehicle.VehicleTelematicsPort}
 * that the telematics module implements for lock/unlock/status commands.
 */
@org.springframework.modulith.ApplicationModule(displayName = "Vehicle")
package com.rentador.vehicle;
