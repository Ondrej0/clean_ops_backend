package com.example.backend_clean_ops.service;

import com.example.backend_clean_ops.dto.request.PayrollExportRequest.*;
import com.example.backend_clean_ops.entity.PayrollTemplate;
import com.example.backend_clean_ops.enums.UserRole;
import com.example.backend_clean_ops.repository.PayrollTemplateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@Service @RequiredArgsConstructor @Transactional(readOnly = true)
public class PayrollTemplateService {
    private final CurrentEmployee current;
    private final PayrollTemplateRepository templates;
    private final PayrollValidation validation;
    private final JsonMapper json;
    public record Entry(UUID id, String name, long version) {}
    public record Template(UUID id, String name, long version, Configuration configuration) {}

    public List<Entry> list() {
        var tenant = current.require(UserRole.MANAGER).getTenant().getId();
        return templates.findByTenantIdOrderByName(tenant).stream()
                .map(t -> new Entry(t.getId(), t.getName(), t.getVersion())).toList();
    }

    private PayrollTemplate find(UUID tenant, UUID id) {
        return templates.findByTenantIdAndId(tenant, id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    public Template load(UUID id) {
        var t = find(current.require(UserRole.MANAGER).getTenant().getId(), id);
        if (t.getConfigurationVersion() != 1) throw new ResponseStatusException(CONFLICT, "Unsupported template version.");
        return new Template(t.getId(), t.getName(), t.getVersion(), json.readValue(t.getConfiguration(), Configuration.class));
    }

    @Transactional
    public Template save(UUID id, SaveTemplate request) {
        var actor = current.require(UserRole.MANAGER);
        var tenant = actor.getTenant().getId();
        validation.validate(tenant, request.configuration());
        if (request.name().chars().anyMatch(Character::isISOControl))
            throw new ResponseStatusException(BAD_REQUEST, "Use a single line for the template name.");
        PayrollTemplate t;
        if (id == null) {
            t = new PayrollTemplate();
            t.setTenantId(tenant);
            t.setCreatedBy(actor.getId());
        } else {
            t = find(tenant, id);
            if (!Objects.equals(request.version(), t.getVersion()))
                throw new ResponseStatusException(CONFLICT, "This template changed. Load it again before saving.");
        }
        t.setName(request.name().strip());
        t.setConfiguration(json.writeValueAsString(request.configuration()));
        t = templates.saveAndFlush(t);
        return new Template(t.getId(), t.getName(), t.getVersion(), request.configuration());
    }

    @Transactional
    public void delete(UUID id) {
        templates.delete(find(current.require(UserRole.MANAGER).getTenant().getId(), id));
    }
}
