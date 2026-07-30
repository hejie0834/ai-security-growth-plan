package com.example.dedup.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertCluster {

    private String name;
    private String summary;
    private String severity;
    private List<String> alertIds;
    private String recommendedAction;
}
