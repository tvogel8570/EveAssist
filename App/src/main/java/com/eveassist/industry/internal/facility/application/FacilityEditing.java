package com.eveassist.industry.internal.facility.application;

import com.eveassist.industry.internal.facility.domain.FacilityStructure;
import com.eveassist.sde.SdeService;
import com.eveassist.sde.SolarSystem;
import com.eveassist.identity.Viewer;
import com.eveassist.industry.FacilityId;
import org.jmolecules.architecture.hexagonal.PrimaryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adding, changing and deleting the viewer's facilities. A facility belongs to the account and is shared by its projects. Changing one makes
 * the costing of a Draft that uses it out of date (the project page says so, from the facility's {@code updatedAt}), and a quote already issued
 * keeps the values it was costed with. Deleting one clears it from the Drafts that use it and adds one to their version, so their costing is out
 * of date as well. The last write wins: a facility has no version of its own.
 */
@Service
@PrimaryPort
@Transactional
public class FacilityEditing {

    private final FacilityRepository facilities;
    private final SdeService sde;

    FacilityEditing(FacilityRepository facilities, SdeService sde) {
        this.facilities = facilities;
        this.sde = sde;
    }

    public FacilityId add(Viewer viewer, FacilityValues values) {
        checkFitting(values);
        return facilities.insert(viewer, values);
    }

    public void change(Viewer viewer, FacilityId id, FacilityValues values) {
        checkFitting(values);
        if (!facilities.update(viewer, id, values)) {
            throw new FacilityNotFoundException();
        }
    }

    /**
     * What the SDE says may be fitted: an Upwell structure it knows, and service modules and rigs that structure can fit and
     * that may be onlined in its security band. An Upwell structure that is not said cannot be checked, so its modules and
     * rigs are taken as typed. Refused with an {@link IllegalArgumentException}, as a value out of range is.
     */
    private void checkFitting(FacilityValues values) {
        var band = values.solarSystemId() == null ? values.securityBand()
                : sde.solarSystem(values.solarSystemId()).map(SolarSystem::band)
                        .orElseThrow(() -> new IllegalArgumentException("No solar system has the id " + values.solarSystemId()));
        if (!(values.structure() instanceof FacilityStructure.Upwell upwell)) {
            return;
        }
        var structure = sde.industryStructure(upwell.type())
                .orElseThrow(() -> new IllegalArgumentException("No industry structure has the type " + upwell.type().value()));
        for (var service : values.services()) {
            var module = sde.serviceModule(service.module().orElseThrow()).orElseThrow();
            if (!module.fits(upwell.type(), structure.group())) {
                throw new IllegalArgumentException(structure.name() + " cannot fit " + module.name());
            }
            if (band != null && !module.allowedIn(band)) {
                throw new IllegalArgumentException(module.name() + " cannot be onlined in this system's security");
            }
        }
        for (var type : values.rigs()) {
            var rig = sde.rig(type).orElseThrow(() -> new IllegalArgumentException("No industry rig has the type " + type.value()));
            if (!rig.fits().contains(structure.group()) || rig.size() != structure.rigSize()) {
                throw new IllegalArgumentException(structure.name() + " cannot fit " + rig.name());
            }
            if (band != null && rig.security().in(band) == null) {
                throw new IllegalArgumentException(rig.name() + " cannot be fitted in this system's security");
            }
        }
    }

    /** Says which station or structure the facility is. */
    public void locate(Viewer viewer, FacilityId id, long locationId) {
        if (!facilities.setLocation(viewer, id, locationId)) {
            throw new FacilityNotFoundException();
        }
    }

    public FacilityDeleted delete(Viewer viewer, FacilityId id) {
        return new FacilityDeleted(facilities.delete(viewer, id).orElseThrow(FacilityNotFoundException::new));
    }
}
