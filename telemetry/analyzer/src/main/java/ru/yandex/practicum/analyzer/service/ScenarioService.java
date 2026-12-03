package ru.yandex.practicum.analyzer.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ActionDefinition;
import ru.yandex.practicum.analyzer.domain.ScenarioDefinition.ConditionDefinition;
import ru.yandex.practicum.analyzer.model.ScenarioAction;
import ru.yandex.practicum.analyzer.model.ScenarioCondition;
import ru.yandex.practicum.analyzer.repository.ScenarioActionRepository;
import ru.yandex.practicum.analyzer.repository.ScenarioConditionRepository;
import ru.yandex.practicum.analyzer.repository.ScenarioRepository;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class ScenarioService {
    private final ScenarioRepository scenarios;
    private final ScenarioConditionRepository conditions;
    private final ScenarioActionRepository actions;

    public ScenarioService(ScenarioRepository scenarios, ScenarioConditionRepository conditions,
                           ScenarioActionRepository actions) {
        this.scenarios = scenarios;
        this.conditions = conditions;
        this.actions = actions;
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<ScenarioDefinition> findByHubId(String hubId) {
        var found = scenarios.findByHubIdOrderByIdAsc(hubId);
        if (found.isEmpty()) {
            return List.of();
        }
        var ids = found.stream().map(scenario -> scenario.getId()).toList();
        var conditionMap = conditions.findAllByScenarioIds(ids).stream()
                .collect(Collectors.groupingBy(link -> link.getScenario().getId()));
        var actionMap = actions.findAllByScenarioIds(ids).stream()
                .collect(Collectors.groupingBy(link -> link.getScenario().getId()));
        return found.stream().map(scenario -> new ScenarioDefinition(scenario.getName(),
                conditionMap.getOrDefault(scenario.getId(), List.of()).stream().map(this::condition).toList(),
                actionMap.getOrDefault(scenario.getId(), List.of()).stream().map(this::action).toList())).toList();
    }

    private ConditionDefinition condition(ScenarioCondition link) {
        var condition = link.getCondition();
        return new ConditionDefinition(link.getSensor().getId(), condition.getType(),
                condition.getOperation(), condition.getValue());
    }

    private ActionDefinition action(ScenarioAction link) {
        var action = link.getAction();
        return new ActionDefinition(link.getSensor().getId(), action.getType(), action.getValue());
    }
}
