package com.jnapanam.sportszone.notification.provider;
import com.jnapanam.sportszone.notification.model.*;
import com.jnapanam.sportszone.notification.service.NotificationProviderSettingsService;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class Fast2SmsNotificationProvider implements SmsNotificationProvider {
    private final RestClient http = RestClient.create();
    private final String url, key, senderId, route, otpUrl, otpId;
    private final NotificationProviderSettingsService settings;

    public Fast2SmsNotificationProvider(
            @Value("${app.notification.sms.fast2sms.url:https://www.fast2sms.com/dev/bulkV2}") String url,
            @Value("${app.notification.sms.fast2sms.api-key:}") String key,
            @Value("${app.notification.sms.fast2sms.sender-id:}") String senderId,
            @Value("${app.notification.sms.fast2sms.route:q}") String route,
            @Value("${app.notification.sms.fast2sms.otp-url:https://www.fast2sms.com/dev/otp/send}") String otpUrl,
            @Value("${app.notification.sms.fast2sms.otp-id:}") String otpId,
            NotificationProviderSettingsService settings) {
        this.url = url;
        this.key = key;
        this.senderId = senderId;
        this.route = route;
        this.otpUrl = otpUrl;
        this.otpId = otpId;
        this.settings = settings;
    }

    @Override public NotificationChannel channel() { return NotificationChannel.SMS; }
    @Override public String name() { return "fast2sms"; }
    @Override public String send(Notification notification) {
        return sendTo(notification.getUser().getMobile(), notification.getMessage());
    }

    @Override public String sendTo(String mobile, String message) {
        String activeKey = settings.value("FAST2SMS_API_KEY", key);
        if (activeKey == null || activeKey.isBlank())
            throw new IllegalStateException("FAST2SMS_API_KEY is not configured");
        String number = normalizedMobile(mobile);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("route", route);
        body.put("message", message);
        body.put("numbers", number);
        String activeSender = settings.value("FAST2SMS_SENDER_ID", senderId);
        if (activeSender != null && !activeSender.isBlank()) body.put("sender_id", activeSender);
        Map response = http.post().uri(url).header("Authorization", activeKey)
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(Map.class);
        if (response != null && Boolean.FALSE.equals(response.get("return")))
            throw new IllegalStateException(String.valueOf(response.getOrDefault("message", "Fast2SMS rejected request")));
        Object id = response == null ? null : response.get("request_id");
        return id == null ? "fast2sms-" + UUID.randomUUID() : id.toString();
    }

    public String sendOtp(String mobile, String otp) {
        String activeKey = settings.value("FAST2SMS_API_KEY", key);
        if (activeKey == null || activeKey.isBlank())
            throw new IllegalStateException("FAST2SMS_API_KEY is not configured");
        String number = normalizedMobile(mobile);
        if (otp == null || !otp.matches("\\d{6}"))
            throw new IllegalArgumentException("A 6 digit numeric OTP is required");
        org.springframework.util.LinkedMultiValueMap<String, String> form =
                new org.springframework.util.LinkedMultiValueMap<>();
        form.add("route", "otp");
        form.add("variables_values", otp);
        form.add("numbers", number);
        Map response = http.post().uri(url).header("Authorization", activeKey)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                .retrieve().body(Map.class);
        if (response == null || Boolean.FALSE.equals(response.get("return"))
                || "false".equalsIgnoreCase(String.valueOf(response.get("return")))) {
            throw new IllegalStateException("Fast2SMS rejected OTP request");
        }
        Object id = response.get("request_id");
        return id == null ? "fast2sms-otp-" + UUID.randomUUID() : id.toString();
    }

    private String normalizedMobile(String mobile) {
        if (mobile == null || mobile.isBlank())
            throw new IllegalArgumentException("A valid 10 digit mobile number is required");
        String digits = mobile.replaceAll("\\D", "");
        String number = digits.startsWith("91") && digits.length() == 12 ? digits.substring(2) : digits;
        if (!number.matches("\\d{10}"))
            throw new IllegalArgumentException("A valid 10 digit mobile number is required");
        return number;
    }
}
