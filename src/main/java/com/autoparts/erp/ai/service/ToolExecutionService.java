package com.autoparts.erp.ai.service;

import com.autoparts.erp.ai.security.AiSecurityService;
import com.autoparts.erp.ai.tools.BusinessTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Executes selected ERP tools in order, enforcing security permissions and
 * handling per-tool failures gracefully without leaking SQL details.
 */
@Service
public class ToolExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ToolExecutionService.class);
    private final BusinessTools businessTools;

    public ToolExecutionService(BusinessTools businessTools) {
        this.businessTools = businessTools;
    }

    public List<ExecutionOutcome> executeAll(
            List<BusinessTools.ToolInvocation> invocations,
            AiSecurityService.AiUser user,
            BooleanSupplier cancelledCheck
    ) {
        List<ExecutionOutcome> outcomes = new ArrayList<>();
        for (BusinessTools.ToolInvocation inv : invocations) {
            if (cancelledCheck != null && cancelledCheck.getAsBoolean()) {
                throw new CancellationException("AI request cancelled.");
            }
            try {
                BusinessTools.ToolResult result = businessTools.execute(inv, user);
                outcomes.add(new ExecutionOutcome(inv, result, null));
            } catch (AccessDeniedException ade) {
                log.warn("ERP tool authorization denied: tool={}, user={}", inv.toolName(), user.subject());
                outcomes.add(new ExecutionOutcome(inv, null, "You are not authorized to access " + inv.toolName() + "."));
            } catch (Exception ex) {
                log.error("ERP tool execution failed: tool={}, error={}", inv.toolName(), ex.getMessage(), ex);
                outcomes.add(new ExecutionOutcome(inv, null, "The requested ERP data is temporarily unavailable."));
            }
        }
        return outcomes;
    }

    public record ExecutionOutcome(
            BusinessTools.ToolInvocation invocation,
            BusinessTools.ToolResult result,
            String errorMessage
    ) {
        public boolean success() {
            return result != null && errorMessage == null;
        }
    }
}
