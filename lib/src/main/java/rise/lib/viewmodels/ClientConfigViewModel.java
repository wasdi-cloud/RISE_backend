package rise.lib.viewmodels;

import rise.lib.config.SecurityConfig;

public class ClientConfigViewModel {
	public boolean activateSubscriptions;

	public ClientConfigViewModel() {
	}

	public ClientConfigViewModel(SecurityConfig oSecurityConfig) {
		this.activateSubscriptions = oSecurityConfig.activateSubscriptions;
	}
}
