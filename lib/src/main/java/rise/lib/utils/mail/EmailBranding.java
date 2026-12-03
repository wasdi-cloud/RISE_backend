package rise.lib.utils.mail;

import java.net.URI;

import rise.lib.config.NotificationsConfig;
import rise.lib.config.NotificationsConfig.EmailBrand;
import rise.lib.config.RiseConfig;

public final class EmailBranding {
	private static final String RISE_LOGO_URL = "https://raw.githubusercontent.com/wasdi-cloud/RISE_client/refs/heads/main/src/assets/rise-assets/logo-white-horizontal.svg";

	private EmailBranding() {}

	public static void validate(NotificationsConfig oConfig) {
		if (oConfig == null) return;
		if (oConfig.emailBrand == null) {
			throw new IllegalArgumentException("notifications.emailBrand must be RISE or EMERGENCY");
		}
		if (oConfig.emailBrand == EmailBrand.EMERGENCY) {
			if (oConfig.emergencyLogoUrl == null || oConfig.emergencyLogoUrl.isBlank()) {
				throw new IllegalArgumentException("notifications.emergencyLogoUrl is required for EMERGENCY emails");
			}
			URI oLogo = URI.create(oConfig.emergencyLogoUrl);
			if (!"https".equalsIgnoreCase(oLogo.getScheme()) || oLogo.getHost() == null
					|| oLogo.getUserInfo() != null || oLogo.getFragment() != null) {
				throw new IllegalArgumentException("notifications.emergencyLogoUrl must be an absolute HTTPS image URL");
			}
		}
	}

	public static String getProductName() {
		return isEmergency() ? "RISE for Emergency" : "RISE";
	}

	public static boolean isEmergency() {
		NotificationsConfig oConfig = RiseConfig.Current.notifications;
		validate(oConfig);
		return oConfig != null && oConfig.emailBrand == EmailBrand.EMERGENCY;
	}

	public static String render(String sTemplate) {
		boolean bEmergency = isEmergency();
		String sLogo = bEmergency ? RiseConfig.Current.notifications.emergencyLogoUrl : RISE_LOGO_URL;
		return sTemplate.replace("%%BRAND_NAME%%", bEmergency ? "RISE for Emergency" : "RISE")
				.replace("%%EMAIL_LOGO_URL%%", escapeAttribute(sLogo))
				.replace("%%EMAIL_LOGO_ALT%%", bEmergency ? "RISE for Emergency" : "")
				.replace("%%EMAIL_SHELL_BACKGROUND%%", bEmergency ? "#fafafa" : "#0c303c")
				.replace("%%EMAIL_ACCENT%%", bEmergency ? "#b91c1c" : "#efba35")
				.replace("%%EMAIL_TEXT%%", bEmergency ? "#57534e" : "#434343")
				.replace("%%EMAIL_HEADING%%", bEmergency ? "#292524" : "#1f1f1f")
				.replace("%%EMAIL_MUTED%%", bEmergency ? "#57534e" : "#8c8c8c")
				.replace("%%EMAIL_BORDER%%", bEmergency ? "#d6d3d1" : "#e6ebf1");
	}

	private static String escapeAttribute(String sValue) {
		return sValue.replace("&", "&amp;").replace("\"", "&quot;")
				.replace("'", "&#39;").replace("<", "&lt;").replace(">", "&gt;");
	}
}
