package com.sbvision.discord;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.ArrayList;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class DiscordConfig {
    public String botToken = "";
    public String webhookUrl = "";
    public List<String> authorizedUserIds = new ArrayList<>();
    public boolean enabled = false;
    public int rateLimitPerMinute = 30;
}
