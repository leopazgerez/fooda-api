package com.fooda.api.catalog.infrastructure.in.web;

import com.fooda.api.catalog.application.port.in.LookupUseCase;
import com.fooda.api.config.SecurityConfig;
import com.fooda.api.config.TimeConfig;
import com.fooda.api.core.domain.catalog.LookupItem;
import com.fooda.api.shared.application.exception.ResourceNotFoundException;
import com.fooda.api.shared.infrastructure.in.web.GlobalExceptionHandler;
import com.fooda.api.user.application.port.out.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LookupsController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class, TimeConfig.class})
class LookupsControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean LookupUseCase lookups;
    @MockitoBean UserRepository users;

    private static org.springframework.test.web.servlet.request.RequestPostProcessor as(String authority) {
        return jwt().jwt(j -> j.subject("5")).authorities(new SimpleGrantedAuthority(authority));
    }

    @Test
    void readNeedsCatalogReadAndReturnsTheRows() throws Exception {
        given(lookups.list("units")).willReturn(List.of(new LookupItem(1L, "g", "Gramos", 1, true, 0L)));
        given(lookups.get("units", "g")).willReturn(new LookupItem(1L, "g", "Gramos", 1, true, 0L));
        given(lookups.list("colors")).willThrow(new ResourceNotFoundException("Lista no encontrada"));
        mvc.perform(get("/api/lookups/units").with(as("SALES_READ"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/lookups/units").with(as("CATALOG_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("g")).andExpect(jsonPath("$[0].name").value("Gramos"))
                .andExpect(jsonPath("$[0].sortOrder").value(1)).andExpect(jsonPath("$[0].active").value(true));
        mvc.perform(get("/api/lookups/units/g").with(as("CATALOG_READ"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.id").value(1));
        mvc.perform(get("/api/lookups/colors").with(as("CATALOG_READ"))).andExpect(status().isNotFound());
    }

    @Test
    void patchNeedsSettingsWriteAndPassesOnlyThePresentFields() throws Exception {
        given(lookups.update(eq("payment-methods"), eq("cash"), argThat(c -> c.name().present()
                && "Contado".equals(c.name().value()) && !c.sortOrder().present() && !c.active().present()
                && Long.valueOf(3).equals(c.version().value())), eq(5L)))
                .willReturn(new LookupItem(2L, "cash", "Contado", 2, true, 4L));
        String body = "{\"name\":\"Contado\",\"version\":3}";
        mvc.perform(patch("/api/lookups/payment-methods/cash").with(as("CATALOG_WRITE"))
                .contentType(APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/lookups/payment-methods/cash").with(as("SETTINGS_WRITE"))
                        .contentType(APPLICATION_JSON).content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Contado")).andExpect(jsonPath("$.version").value(4));
        mvc.perform(patch("/api/lookups/payment-methods/cash").with(as("SETTINGS_WRITE"))
                        .contentType(APPLICATION_JSON).content("{\"active\":null}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("active"));
    }
}
