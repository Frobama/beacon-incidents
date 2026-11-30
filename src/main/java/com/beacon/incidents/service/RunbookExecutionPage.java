package com.beacon.incidents.service;

import com.beacon.incidents.domain.RunbookExecution;
import java.util.List;

public record RunbookExecutionPage(List<RunbookExecution> items, boolean hasNext) {
}
