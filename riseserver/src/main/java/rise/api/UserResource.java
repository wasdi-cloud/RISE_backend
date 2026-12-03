
package rise.api;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import rise.Rise;
import rise.lib.business.*;

import rise.lib.config.RiseConfig;
import rise.lib.data.*;

import rise.lib.utils.PasswordAuthentication;
import rise.lib.utils.PermissionsUtils;
import rise.lib.utils.Utils;
import rise.lib.utils.date.DateUtils;
import rise.lib.utils.i8n.LangUtils;
import rise.lib.utils.i8n.Languages;
import rise.lib.utils.i8n.StringCodes;
import rise.lib.utils.log.RiseLog;
import rise.lib.utils.mail.MailUtils;
import rise.lib.viewmodels.*;

@Path("usr")
public class UserResource {

	@GET
	@Produces(MediaType.APPLICATION_JSON)
	public Response getUser(@HeaderParam("x-session-token") String sSessionId) {
		try {
			// Do not check the password expiration here: we need to distinguish an expired password from an invalid session
			User oUser = Rise.getUserFromSession(sSessionId, false);

			if (oUser == null) {
				RiseLog.warnLog("UserResource.getUser: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}

			if (PasswordAuthentication.isPasswordExpired(oUser)) {
				RiseLog.warnLog("UserResource.getUser: password expired for user " + oUser.getUserId());

				// Returning this specific code forces the Angular App to drop the session and redirect.
				ErrorViewModel oErrorViewModel = new ErrorViewModel(StringCodes.WARNING_API_PASSWORD_EXPIRED.name(), Status.TEMPORARY_REDIRECT.getStatusCode());
				return Response.status(Status.TEMPORARY_REDIRECT).entity(oErrorViewModel).build();
			}

			UserViewModel oUserViewModel = (UserViewModel) RiseViewModel.getFromEntity(UserViewModel.class.getName(), oUser);
			oUserViewModel.config = new ClientConfigViewModel(RiseConfig.Current.security);

			return Response.ok(oUserViewModel).build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.getUser: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	public Response updateUser(@HeaderParam("x-session-token") String sSessionId, UserViewModel oUserViewModel) {
		try {

			User oUser = Rise.getUserFromSession(sSessionId);
			if (oUser == null) {
				RiseLog.warnLog("UserResource.updateUser: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			if (oUserViewModel == null) {
				RiseLog.warnLog("UserResource.updateUser: user VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			// update name , surname and mobile in user entity
			if (!Utils.isNullOrEmpty(oUserViewModel.name)) {
				oUser.setName(oUserViewModel.name);
			}
			String sOldUserId = oUser.getUserId();
			boolean bUserIdChanged = !Utils.isNullOrEmpty(oUserViewModel.userId) && !oUserViewModel.userId.equals(sOldUserId);
			
			if (bUserIdChanged) {
				PasswordAuthentication oPasswordAuthentication = new PasswordAuthentication();
				
				if (!oPasswordAuthentication.isValidUserId(oUserViewModel.userId)) {
					RiseLog.warnLog("UserResource.updateUser: new user id is not valid");
					return Response.status(Status.BAD_REQUEST).build();
				}
				
				UserRepository oUserRepository = new UserRepository();
				
				if (oUserRepository.getUser(oUserViewModel.userId) != null) {
					RiseLog.warnLog("UserResource.updateUser: user id already in use");
					ErrorViewModel oErrorViewModel = new ErrorViewModel(StringCodes.ERROR_API_USERID_ALREADY_EXISTS.name(), Status.CONFLICT.getStatusCode());
					return Response.status(Status.CONFLICT).entity(oErrorViewModel).build();
				}
				
				oUser.setUserId(oUserViewModel.userId);
			}
			if (!Utils.isNullOrEmpty(oUserViewModel.surname)) {
				oUser.setSurname(oUserViewModel.surname);
			}
			if (!Utils.isNullOrEmpty(oUserViewModel.mobile)) {
				oUser.setMobile(oUserViewModel.mobile);
			}
			if (!Utils.isNullOrEmpty(oUserViewModel.internationalPrefix)) {
				oUser.setInternationalPrefix(oUserViewModel.internationalPrefix);
			}
            
			// NEW: Save the user's default base map preference
			if (!Utils.isNullOrEmpty(oUserViewModel.defaultBaseMap)) {
				oUser.setDefaultBaseMap(oUserViewModel.defaultBaseMap);
			}
			
			UserRepository oUserRepository = new UserRepository();
			oUserRepository.updateUserByEmail(oUser);
			
			if (bUserIdChanged) {
				// Sessions are bound to the old user id: invalidate them, the user must login again
				SessionRepository oSessionRepository = new SessionRepository();
				oSessionRepository.deleteSessionsByUserId(sOldUserId);
			}
			
			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.updateUser: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("notification-update")
	public Response updateUserNotificationSettings(@HeaderParam("x-session-token") String sSessionId,
			UserViewModel oUserViewModel) {
		try {

			User oUser = Rise.getUserFromSession(sSessionId);
			if (oUser == null) {
				RiseLog.warnLog("UserResource.updateUserNotificationSettings: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			if (oUserViewModel == null) {
				RiseLog.warnLog("UserResource.updateUserNotificationSettings: user VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// update name , surname and mobile in user entity

			oUser.setNotifyActivities(oUserViewModel.notifyActivities);
			oUser.setNotifyMaintenance(oUserViewModel.notifyMaintenance);
			oUser.setNotifyNewsletter(oUserViewModel.notifyNewsletter);

			UserRepository oUserRepository = new UserRepository();
			oUserRepository.updateUser(oUser);

			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.updateUserNotificationSettings: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("change-language")
	public Response updateUserLanguageSettings(@HeaderParam("x-session-token") String sSessionId,
			UserViewModel oUserViewModel) {
		try {

			User oUser = Rise.getUserFromSession(sSessionId);
			if (oUser == null) {
				RiseLog.warnLog("UserResource.updateUserLanguageSettings: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			if (oUserViewModel == null) {
				RiseLog.warnLog("UserResource.updateUserLanguageSettings: user VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			if (Utils.isNullOrEmpty(oUserViewModel.defaultLanguage)) {
				RiseLog.warnLog("UserResource.updateUserLanguageSettings: language is null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			oUser.setDefaultLanguage(oUserViewModel.defaultLanguage);
			UserRepository oUserRepository = new UserRepository();
			oUserRepository.updateUser(oUser);

			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.updateUserLanguageSettings: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("change-email")
	public Response changeUserEmail(@HeaderParam("x-session-token") String sSessionId,
			ChangeEmailViewModel oChangeEmailViewModel) {
		try {

			User oUser = Rise.getUserFromSession(sSessionId);
			if (oUser == null) {
				RiseLog.warnLog("UserResource.updateUser: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			if (Utils.isNullOrEmpty(oChangeEmailViewModel.newEmail)) {
				RiseLog.warnLog("UserResource.changeUserEmail: new email is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (Utils.isNullOrEmpty(oChangeEmailViewModel.oldEmail)) {
				RiseLog.warnLog("UserResource.changeUserEmail: old email is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (!oChangeEmailViewModel.oldEmail.equals(oUser.getEmail())) {
				RiseLog.warnLog("UserResource.changeUserEmail: email does not match");
				return Response.status(Status.BAD_REQUEST).build();
			}
			// check if the new email is used in another account
			UserRepository oUserRepository = new UserRepository();
			if (oUserRepository.getUserByEmail(oChangeEmailViewModel.newEmail) != null) {
				RiseLog.warnLog("UserResource.changeUserEmail: there is already an account linked to this email");
				return Response.status(Status.CONFLICT).build();
			}
			// Generate the Confirmation Code
			String sConfirmationCode = Utils.getRandomName();
			// save user confirmation code in Change email request
			ChangeEmailRequest oChangeEmailRequest = new ChangeEmailRequest();
			oChangeEmailRequest.setId(Utils.getRandomName());
			oChangeEmailRequest.setConfirmationCode(sConfirmationCode);
			oChangeEmailRequest.setNewEmail(oChangeEmailViewModel.newEmail);
			oChangeEmailRequest.setOldEmail(oChangeEmailViewModel.oldEmail);

			ChangeEmailRequestRepository oChnageChangeEmailRequestRepository = new ChangeEmailRequestRepository();
			oChnageChangeEmailRequestRepository.add(oChangeEmailRequest);

			// Get localized title and message

			String sUserLanguage;
			String sDefaultLanguageCode = oUser.getDefaultLanguage(); // Get the language code once

			try {
				if(Utils.isNullOrEmpty(sDefaultLanguageCode)){
					sUserLanguage = Languages.EN.name();
				}else{
					sUserLanguage = Languages.valueOf(sDefaultLanguageCode.toUpperCase()).name();
				}
			} catch (IllegalArgumentException e) {
				RiseLog.debugLog("UserResource.changeUserEmail: Invalid language code '" + sDefaultLanguageCode + "' found. Defaulting to English.");
				sUserLanguage = Languages.EN.name();
			}
			String sTitle = LangUtils.getLocalizedString(StringCodes.NOTIFICATIONS_CHANGE_MAIL_TITLE.name(), sUserLanguage);
			String sMessage = LangUtils.getLocalizedString(StringCodes.NOTIFICATIONS_CHANGE_MAIL_MESSAGE.name(), sUserLanguage);

			// Generate the confirmation Link: NOTE THIS MUST TARGET The CLIENT!!
			String sLink = RiseConfig.Current.security.changeEmailConfirm;

			sLink += "?code=" + sConfirmationCode + "&mail=" + oChangeEmailViewModel.newEmail;

			// We replace the link in the message
			sMessage = sMessage.replace("%%LINK%%", sLink);

			// And we send an email to the user waiting for him to confirm!
			MailUtils.sendEmail(RiseConfig.Current.notifications.riseAdminMail, oChangeEmailViewModel.newEmail, sTitle,
					sMessage, true);
			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.changeUserEmail: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("confirm-new-email")
	public Response confirmUserNewEmail(ConfirmEmailChangeViewModel oConfirmVM) {
		try {
			// Check we have VM
			if (oConfirmVM == null) {
				RiseLog.warnLog("AuthResource.confirmInvitedUser: confirm VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// Need new mail
			if (Utils.isNullOrEmpty(oConfirmVM.newEmail)) {
				RiseLog.warnLog("AuthResource.confirmInvitedUser: user mail null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// And code
			if (Utils.isNullOrEmpty(oConfirmVM.confirmationCode)) {
				RiseLog.warnLog("AuthResource.confirmInvitedUser: confirmation code null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			// Need old mail
			if (Utils.isNullOrEmpty(oConfirmVM.oldEmail)) {
				RiseLog.warnLog("AuthResource.confirmInvitedUser: user mail null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// The user should already be here
			UserRepository oUserRepository = new UserRepository();
			User oUser = oUserRepository.getUserByEmail(oConfirmVM.oldEmail);

			if (oUser == null) {
				RiseLog.warnLog("AuthResource.confirmInvitedUser: cannot find user " + oConfirmVM.oldEmail);
				return Response.status(Status.BAD_REQUEST).build();
			}
			// The confirmation code should be the same
			ChangeEmailRequestRepository oChangeEmailRequestRepository = new ChangeEmailRequestRepository();
			ChangeEmailRequest oChangeEmailRequest = oChangeEmailRequestRepository
					.getChangeEmailRequestByOldEmail(oConfirmVM.oldEmail);
			if (!oChangeEmailRequest.getConfirmationCode().equals(oConfirmVM.confirmationCode)) {
				RiseLog.warnLog(
						"AuthResource.confirmInvitedUser: wrong confirmation code " + oConfirmVM.confirmationCode);
				return Response.status(Status.BAD_REQUEST).build();
			}

			oUser.setEmail(oConfirmVM.newEmail);
			oUserRepository.updateUser(oUser);
			oChangeEmailRequestRepository.delete(oChangeEmailRequest.getId());

			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.confirmNewEmail: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Produces(MediaType.APPLICATION_JSON)
	@Path("change_password")
	public Response changeUserPassword(@HeaderParam("x-session-token") String sSessionId, ChangePasswordRequestViewModel oRequestVM) {
		try {

			User oUser = Rise.getUserFromSession(sSessionId);
			if (oUser == null) {
				RiseLog.warnLog("UserResource.changeUserPassword: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			if (oRequestVM == null) {
				RiseLog.warnLog("UserResource.changeUserPassword: request VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (Utils.isNullOrEmpty(oRequestVM.newPassword)) {
				RiseLog.warnLog("UserResource.changeUserPassword: user new password is null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			if (Utils.isNullOrEmpty(oRequestVM.oldPassword)) {
				RiseLog.warnLog("UserResource.changeUserPassword: user old password is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			// check the password
			PasswordAuthentication oPasswordAuthentication = new PasswordAuthentication();
			if (!oPasswordAuthentication.authenticate(oRequestVM.oldPassword.toCharArray(), oUser.getPassword())) {
				RiseLog.warnLog("UserResource.changeUserPassword: old password not valid");
				return Response.status(Status.BAD_REQUEST).build();
			}
			// check the new password
			if (!oPasswordAuthentication.isValidPassword(oRequestVM.newPassword)) {
				RiseLog.warnLog("UserResource.changeUserPassword: new password invalid");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// Create the OTP Entity
			OTP oOTP = new OTP();
			oOTP.setId(Utils.getRandomName());
			oOTP.setSecretCode(Utils.getOTPPassword());
			oOTP.setUserId(oUser.getUserId());
			oOTP.setValidated(false);
			oOTP.setOperation(OTPOperations.CHANGE_PASSWORD.name());
			oOTP.setTimestamp(DateUtils.getNowAsDouble());

			// Add it to the Db
			OTPRepository oOTPRepository = new OTPRepository();
			oOTPRepository.add(oOTP);

			RiseLog.debugLog("UserResource.changeUserPassword: created OTP " + oOTP.getId());

			PasswordChangeRequest oPasswordChangeRequest = new PasswordChangeRequest();
			PasswordChangeRequestRepository oPasswordChangeRequestRepository = new PasswordChangeRequestRepository();
			// saving new password with the otp id to later retrieve it
			oPasswordChangeRequest.setOtpId(oOTP.getId());
			oPasswordChangeRequest.setPasswordChangeType(OTPOperations.CHANGE_PASSWORD.name());
			oPasswordChangeRequest.setPassword(oPasswordAuthentication.hash(oRequestVM.newPassword.toCharArray()));
			oPasswordChangeRequest.setUserId(oOTP.getUserId());
			oPasswordChangeRequestRepository.add(oPasswordChangeRequest);

			// Create the view model
			OTPViewModel oOTPViewModel = (OTPViewModel) RiseViewModel.getFromEntity(OTPViewModel.class.getName(), oOTP);

			// Create the verify API address
			oOTPViewModel.verifyAPI = RiseConfig.Current.serverApiAddress;
			if (!oOTPViewModel.verifyAPI.endsWith("/"))
				oOTPViewModel.verifyAPI += "/";
			oOTPViewModel.verifyAPI += "usr/verify_password_change";

			// Get localized title and message
			String sUserLanguage;
			String sDefaultLanguageCode = oUser.getDefaultLanguage(); // Get the language code once

			try {
				if(Utils.isNullOrEmpty(sDefaultLanguageCode)){
					sUserLanguage = Languages.EN.name();
				}else{
					sUserLanguage = Languages.valueOf(sDefaultLanguageCode.toUpperCase()).name();
				}
			} catch (IllegalArgumentException e) {
				RiseLog.debugLog("UserResource.changeUserPassword: Invalid language code '" + sDefaultLanguageCode + "' found. Defaulting to English.");
				sUserLanguage = Languages.EN.name();
			}
			String sTitle = LangUtils.getLocalizedString(StringCodes.OTP_TITLE.name(), sUserLanguage);
			String sMessage = LangUtils.getLocalizedString(StringCodes.OTP_MESSAGE.name(), sUserLanguage);

			// We replace the code in the message
			sMessage = sMessage.replace("%%CODE%%", oOTP.getSecretCode());
			// We replace the action in the message
    		sMessage = sMessage.replace("%%ACTION%%", "password reset");

			// Send the OTP
			MailUtils.sendEmail(oUser.getEmail(), sTitle, sMessage);

			// Return the OTP View Mode
			return Response.ok(oOTPViewModel).build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.changeUserPassword: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}
	

	@POST
	@Path("change_password_verify")
	public Response verifyPasswordChange(@HeaderParam("x-session-token") String sSessionId, OTPVerifyViewModel oOTPVerifyVM) {

		try {
			
			User oUser = Rise.getUserFromSession(sSessionId);

			if (oUser == null) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			

			ErrorViewModel oErrorViewModel = new ErrorViewModel(StringCodes.ERROR_API_WRONG_OTP.name(), Status.BAD_REQUEST.getStatusCode());
			// Validate inputs
			if (oOTPVerifyVM == null) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: OTP info null, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			if (Utils.isNullOrEmpty(oOTPVerifyVM.id)) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: operation id null or empty, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			if (Utils.isNullOrEmpty(oOTPVerifyVM.userId)) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: user Id null or empty, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			OTPRepository oOTPRepository = new OTPRepository();

			OTP oDbOTP = oOTPRepository.getOTP(oOTPVerifyVM.id);

			if (oDbOTP == null) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: otp not found, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.getUserId().equals(oOTPVerifyVM.userId)) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: otp user id does not match, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.isValidated()) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: otp not validated, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.getOperation().equals(OTPOperations.CHANGE_PASSWORD.name())) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: otp action not correct, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			// Check if we have a user
			UserRepository oUserRepository = new UserRepository();
			User oOtpUser = oUserRepository.getUser(oOTPVerifyVM.userId);

			if (oOtpUser == null) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: user not found");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			
			if (!oOtpUser.getUserId().equals(oUser.getUserId())) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: Otp user does not match the session one");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();				
			}
			
			PasswordAuthentication oPasswordAuthentication = new PasswordAuthentication();
			PasswordChangeRequestRepository oPasswordChangeRequestRepository = new PasswordChangeRequestRepository();
			PasswordChangeRequest oChangeRequest = oPasswordChangeRequestRepository
					.getPasswordChangeRequestByOTPId(oOTPVerifyVM.id);
			
			if (oChangeRequest == null || Utils.isNullOrEmpty(oChangeRequest.getPassword())) {
				RiseLog.warnLog("UserResource.verifyPasswordChange: password change request not found");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			
			oUser.setPassword(oPasswordAuthentication.hash(oChangeRequest.getPassword().toCharArray()));
			oUser.setLastPasswordUpdateDate(DateUtils.getNowAsDouble());
			oOTPRepository.delete(oOTPVerifyVM.id);
			oUserRepository.updateUser(oUser);
			
			// Invalidate all the other sessions of the user, keeping the current one alive
			SessionRepository oSessionRepository = new SessionRepository();
			oSessionRepository.deleteOtherSessionsOfUser(oUser.getUserId(), sSessionId);
			
			RiseLog.debugLog("UserResource.verifyPasswordChange");
			return Response.ok().build();

		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.verifyPasswordChange: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Produces(MediaType.APPLICATION_JSON)
	@Path("delete-user")
	public Response deleteUser(@HeaderParam("x-session-token") String sSessionId) {
		try {
			User oUser = Rise.getUserFromSession(sSessionId);

			if (oUser == null) {
				RiseLog.warnLog("UserResource.deleteUser: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}

			if (oUser.getRole() == UserRole.RISE_ADMIN) {
				RiseLog.warnLog("UserResource.deleteUser: super-admin deletion is database-managed");
				return Response.status(Status.FORBIDDEN).build();
			}
			
			UserRepository oUserRepository = new UserRepository();
			
			boolean bIsAdmin = PermissionsUtils.isAdmin(oUser);
			
			if (bIsAdmin) {
				// Get the list of administrators
				List<User> aoAdmins = oUserRepository.getAdminsOfOrganization(oUser.getOrganizationId());
				// And the list of users
				List<User> aoUsers = oUserRepository.getUsersByOrganizationId(oUser.getOrganizationId());
				
				if (aoUsers.size()>1 && aoAdmins.size()==1) {
					if (aoAdmins.get(0).getUserId().equals(oUser.getUserId())) {
						// org has only the current user as admin
						RiseLog.warnLog("UserResource.deleteUser: the current user is the only last admin for the org that have also other users");
						return Response.status(Status.FORBIDDEN).build();						
					}
				}				
			}
			
			// Create the OTP Entity
			OTP oOTP = new OTP();
			oOTP.setId(Utils.getRandomName());
			oOTP.setSecretCode(Utils.getOTPPassword());
			oOTP.setUserId(oUser.getUserId());
			oOTP.setValidated(false);
			oOTP.setOperation(OTPOperations.DELETE_USER.name());
			oOTP.setTimestamp(DateUtils.getNowAsDouble());

			// Add it to the Db
			OTPRepository oOTPRepository = new OTPRepository();
			oOTPRepository.add(oOTP);

			RiseLog.debugLog("UserResource.deleteUser: created OTP " + oOTP.getId());

			// Create the view model
			OTPViewModel oOTPViewModel = (OTPViewModel) RiseViewModel.getFromEntity(OTPViewModel.class.getName(), oOTP);

			// Create the verify API address
			oOTPViewModel.verifyAPI = RiseConfig.Current.serverApiAddress;
			if (!oOTPViewModel.verifyAPI.endsWith("/"))
				oOTPViewModel.verifyAPI += "/";
			oOTPViewModel.verifyAPI += "usr/verify_delete_user";

			// Get localized title and message

			String sUserLanguage;
			String sDefaultLanguageCode = oUser.getDefaultLanguage(); // Get the language code once

			try {
				if(Utils.isNullOrEmpty(sDefaultLanguageCode)){
					sUserLanguage = Languages.EN.name();
				}else{
					sUserLanguage = Languages.valueOf(sDefaultLanguageCode.toUpperCase()).name();
				}
			} catch (IllegalArgumentException e) {
				RiseLog.debugLog("UserResource.deleteUser: Invalid language code '" + sDefaultLanguageCode + "' found. Defaulting to English.");
				sUserLanguage = Languages.EN.name();
			}
			String sTitle = LangUtils.getLocalizedString(StringCodes.OTP_TITLE.name(), sUserLanguage);
			String sMessage = LangUtils.getLocalizedString(StringCodes.OTP_MESSAGE.name(), sUserLanguage);

			// We replace the code in the message
			sMessage = sMessage.replace("%%CODE%%", oOTP.getSecretCode());

			//todo find a way to replace the value in their correct language
			sMessage = sMessage.replace("%%ACTION%%", "Delete User");

			// Send the OTP
			MailUtils.sendEmail(oUser.getEmail(), sTitle, sMessage);

			// Return the OTP View Mode
			return Response.ok(oOTPViewModel).build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.deleteUser: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@DELETE
	@Path("verify_delete_user")
	public Response verifyDeleteUser(@HeaderParam("x-session-token") String sSessionId, OTPVerifyViewModel oOTPVerifyVM) {
		try {
			User oUser = Rise.getUserFromSession(sSessionId);

			if (oUser == null) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}

			ErrorViewModel oErrorViewModel = new ErrorViewModel(StringCodes.ERROR_API_WRONG_OTP.name(), Status.BAD_REQUEST.getStatusCode());

			// Validate inputs
			if (oOTPVerifyVM == null) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: OTP info null, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			if (Utils.isNullOrEmpty(oOTPVerifyVM.id)) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: operation id null or empty, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			if (Utils.isNullOrEmpty(oOTPVerifyVM.userId)) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: user Id null or empty, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			OTPRepository oOTPRepository = new OTPRepository();

			OTP oDbOTP = oOTPRepository.getOTP(oOTPVerifyVM.id);

			if (oDbOTP == null) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: otp not found, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.getUserId().equals(oOTPVerifyVM.userId)) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: otp user id does not match, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.isValidated()) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: otp not validated, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.getOperation().equals(OTPOperations.DELETE_USER.name())) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: otp action not correct, user not authenticated");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}

			// Check if we have a user
			UserRepository oUserRepository = new UserRepository();
			User oOtpUser = oUserRepository.getUser(oOTPVerifyVM.userId);

			if (oOtpUser == null) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: user not found");
				return Response.status(Status.BAD_REQUEST).entity(oErrorViewModel).build();
			}
			
			if (!oOtpUser.getUserId().equals(oUser.getUserId())) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: OTP user does not match session user");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();				
			}
			
			if (oUser.getRole() == UserRole.RISE_ADMIN) {
				RiseLog.warnLog("UserResource.verifyDeleteUser: super-admin deletion is database-managed");
				return Response.status(Status.FORBIDDEN).build();
			}

			boolean bIsAdmin = PermissionsUtils.isAdmin(oUser);
			
			if (bIsAdmin) {
				// Get the list of administrators
				List<User> aoAdmins = oUserRepository.getAdminsOfOrganization(oUser.getOrganizationId());
				// And the list of users
				List<User> aoUsers = oUserRepository.getUsersByOrganizationId(oUser.getOrganizationId());
				
				if (aoUsers.size()>1 && aoAdmins.size()==1) {
					// If this is the only admin of this org that has more users, we want to delete the org before
					if (aoAdmins.get(0).getUserId().equals(oUser.getUserId())) {
						// org has only the current user as admin
						RiseLog.warnLog("UserResource.verifyDeleteUser: the current user is the only last admin for the org that have also other users");
						return Response.status(Status.FORBIDDEN).build();						
					}
				}
				else if (aoUsers.size()==1 && aoAdmins.size()==1) {
					if (aoAdmins.get(0).getUserId().equals(oUser.getUserId())) {
						// This is my own and personal org: clean all
						OrganizationResource oOrganizationResource = new OrganizationResource();
						oOrganizationResource.internalDeleteOrganization(sSessionId, oUser);
					}
				}
				
			}
			
			oOTPRepository.delete(oOTPVerifyVM.id);
			
			UserResourcePermissionRepository oUserResourcePermissionRepository = new UserResourcePermissionRepository();
			
			oUserResourcePermissionRepository.deleteByOwnerUserId(oUser.getUserId());
			oUserResourcePermissionRepository.deleteByTargetUserId(oUser.getUserId());
			
			// We can now just delete user
			oUserRepository.deleteByUserId(oUser.getUserId());
			// email the user  telling him his account is deleted
			// Get localized title and message

			String sUserLanguage;
			String sDefaultLanguageCode = oUser.getDefaultLanguage(); // Get the language code once

			try {
				if(Utils.isNullOrEmpty(sDefaultLanguageCode)){
					sUserLanguage = Languages.EN.name();
				}else{
					sUserLanguage = Languages.valueOf(sDefaultLanguageCode.toUpperCase()).name();
				}
			} catch (IllegalArgumentException e) {
				RiseLog.debugLog("UserResource.verifyDeleteUser: Invalid language code '" + sDefaultLanguageCode + "' found. Defaulting to English.");
				sUserLanguage = Languages.EN.name();
			}
			String sTitle = LangUtils.getLocalizedString(StringCodes.NOTIFICATIONS_DELETE_ACCOUNT_TITLE.name(), sUserLanguage);
			String sMessage = LangUtils.getLocalizedString(StringCodes.NOTIFICATIONS_DELETE_ACCOUNT_MESSAGE.name(), sUserLanguage);

			//get the organization so we can fill the message with organization name
			OrganizationRepository oOrganizationRepository = new OrganizationRepository();
			Organization oOrg=oOrganizationRepository.getOrganization(oUser.getOrganizationId());
			//replace organization name and username in a message

			// The org may have been already deleted (personal org): the user is already deleted, so never fail here
			String sOrgName = (oOrg != null && !Utils.isNullOrEmpty(oOrg.getName())) ? oOrg.getName() : "";
			String sUserName = !Utils.isNullOrEmpty(oUser.getName()) ? oUser.getName() : oUser.getUserId();
			
			sMessage = sMessage.replace("%%ORG_NAME%%", sOrgName);
			sMessage = sMessage.replace("%%USER_NAME%%", sUserName);
						// And we email the user waiting for him to confirm!
			MailUtils.sendEmail(RiseConfig.Current.notifications.riseAdminMail, oUser.getEmail(), sTitle, sMessage, true);

			return Response.ok().build();
		}
		catch (Exception oEx) {
			RiseLog.errorLog("UserResource.verifyDeleteUser: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("change-role")
	public Response changeUserRole(@HeaderParam("x-session-token") String sSessionId, UserViewModel oUserViewModel) {
		try {
			User oUser = Rise.getUserFromSession(sSessionId);
			if (oUser == null) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: invalid Session");
				return Response.status(Status.UNAUTHORIZED).build();
			}
			
			boolean bIsRiseAdmin = PermissionsUtils.isRiseAdmin(oUser);
			
			if (!(PermissionsUtils.isAdmin(oUser) || bIsRiseAdmin)) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: not an admin");
				return Response.status(Status.FORBIDDEN).build();
			}
			if (oUserViewModel == null) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: user vm is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (oUserViewModel.role == null) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: user role is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (Utils.isNullOrEmpty(oUserViewModel.userId)) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: user id is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (!UserRole.isValid(oUserViewModel.role.name())) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: user role is unvalid");
				return Response.status(Status.BAD_REQUEST).build();
			}
			
			if (oUserViewModel.role.equals(UserRole.RISE_ADMIN)) {
				RiseLog.warnLog("UserResource.changeUserRole: super-admin roles are database-managed");
				return Response.status(Status.FORBIDDEN).build();				
			}
			
			UserRepository oUserRepository = new UserRepository();
			User oUserToBeChanged = oUserRepository.getUser(oUserViewModel.userId);
			
			if (oUserToBeChanged == null) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: target user does not exists");
				return Response.status(Status.BAD_REQUEST).build();				
			}

			if (oUserToBeChanged.getRole() == UserRole.RISE_ADMIN) {
				RiseLog.warnLog("UserResource.changeUserRole: super-admin roles are database-managed");
				return Response.status(Status.FORBIDDEN).build();
			}
			
			if (oUserToBeChanged.getUserId().equals(oUser.getUserId())) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: a user cannot change his own role");
				return Response.status(Status.FORBIDDEN).build();				
			}
			
			if (!bIsRiseAdmin && (Utils.isNullOrEmpty(oUser.getOrganizationId()) || !oUser.getOrganizationId().equals(oUserToBeChanged.getOrganizationId()))) {
				RiseLog.warnLog("OrganizationResource.changeUserRole: target user not of same org");
				return Response.status(Status.FORBIDDEN).build();				
			}
			
			oUserToBeChanged.setRole(oUserViewModel.role);
			oUserRepository.updateUser(oUserToBeChanged);
			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("OrganizationResource.changeUserRole: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("change-expired-password")
	public Response changeExpiredPassword(ChangeExpiredPasswordRequestViewModel oRequestVM) {
		try {

			if (oRequestVM == null) {
				RiseLog.warnLog("UserResource.changeExpiredPassword: request VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			if (Utils.isNullOrEmpty(oRequestVM.userId)) {
				RiseLog.warnLog("UserResource.changeExpiredPassword: user id is null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			
			UserRepository oUserRepository = new UserRepository();
			User oUser = oUserRepository.getUser(oRequestVM.userId);
			
			if (oUser == null) {
				RiseLog.warnLog("UserResource.changeExpiredPassword: user does not exists in the database");
				return Response.status(Status.FORBIDDEN).build();
			}
			
			if (Utils.isNullOrEmpty(oRequestVM.password)) {
				RiseLog.warnLog("UserResource.changeExpiredPassword: user password is null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			PasswordAuthentication oPasswordAuthentication = new PasswordAuthentication();
			// check the new password
			if (!oPasswordAuthentication.isValidPassword(oRequestVM.password)) {
				RiseLog.warnLog("UserResource.changeExpiredPassword: password invalid");
				return Response.status(Status.BAD_REQUEST).build();
			}
			
			// Create the OTP Entity
			OTP oOTP = new OTP();
			oOTP.setId(Utils.getRandomName());
			oOTP.setSecretCode(Utils.getOTPPassword());
			oOTP.setUserId(oRequestVM.userId);
			oOTP.setValidated(false);
			oOTP.setOperation(OTPOperations.CHANGE_EXPIRED_PASSWORD.name());
			oOTP.setTimestamp(DateUtils.getNowAsDouble());

			// Add it to the Db
			OTPRepository oOTPRepository = new OTPRepository();
			oOTPRepository.add(oOTP);

			RiseLog.debugLog("UserResource.changeExpiredPassword: created OTP " + oOTP.getId());

			PasswordChangeRequest oPasswordChangeRequest = new PasswordChangeRequest();
			PasswordChangeRequestRepository oPasswordChangeRequestRepository = new PasswordChangeRequestRepository();
			
			// saving new password with the otp id to later retrieve it
			oPasswordChangeRequest.setOtpId(oOTP.getId());
			oPasswordChangeRequest.setPasswordChangeType(OTPOperations.CHANGE_EXPIRED_PASSWORD.name());
			oPasswordChangeRequest.setPassword(oPasswordAuthentication.hash(oRequestVM.password.toCharArray()));	
			oPasswordChangeRequest.setUserId(oOTP.getUserId());
			oPasswordChangeRequestRepository.add(oPasswordChangeRequest);

			// Create the view model
			OTPViewModel oOTPViewModel = (OTPViewModel) RiseViewModel.getFromEntity(OTPViewModel.class.getName(), oOTP);

			// Create the verify API address
			oOTPViewModel.verifyAPI = RiseConfig.Current.serverApiAddress;
			if (!oOTPViewModel.verifyAPI.endsWith("/"))
				oOTPViewModel.verifyAPI += "/";
			oOTPViewModel.verifyAPI += "usr/verify_expired_password_change";

			// Get localized title and message
			String sUserLanguage;
			String sDefaultLanguageCode = oUser.getDefaultLanguage(); // Get the language code once

			try {
				if(Utils.isNullOrEmpty(sDefaultLanguageCode)){
					sUserLanguage = Languages.EN.name();
				}else{
					sUserLanguage = Languages.valueOf(sDefaultLanguageCode.toUpperCase()).name();
				}
			} catch (IllegalArgumentException e) {
				RiseLog.debugLog("UserResource.changeExpiredPassword: Invalid language code '" + sDefaultLanguageCode + "' found. Defaulting to English.");
				sUserLanguage = Languages.EN.name();
			}
			String sTitle = LangUtils.getLocalizedString(StringCodes.OTP_TITLE.name(), sUserLanguage);	// TODO: do we need to change these codes
			String sMessage = LangUtils.getLocalizedString(StringCodes.OTP_MESSAGE.name(), sUserLanguage); // TODO: do we need to change these codes

			// We replace the code in the message
			sMessage = sMessage.replace("%%CODE%%", oOTP.getSecretCode());
			// We replace the action in the message
    		sMessage = sMessage.replace("%%ACTION%%", "password reset");

			// Send the OTP
			MailUtils.sendEmail(oUser.getEmail(), sTitle, sMessage);

			// Return the OTP View Mode
			return Response.ok(oOTPViewModel).build();

		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.changeExpiredPassword: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}
	
	
	@POST
	@Path("change_expired_password_verify")
	public Response verifyExpiredPasswordChange(OTPVerifyViewModel oOTPVerifyVM) {

		try {

			ErrorViewModel oErrorViewModel = new ErrorViewModel(StringCodes.ERROR_API_WRONG_OTP.name(), Status.FORBIDDEN.getStatusCode());
			
			// Validate inputs
			if (oOTPVerifyVM == null) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: OTP info null, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}
			if (Utils.isNullOrEmpty(oOTPVerifyVM.id)) {
				RiseLog.warnLog(
						"UserResource.verifyExpiredPasswordChange: operation id null or empty, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}
			if (Utils.isNullOrEmpty(oOTPVerifyVM.userId)) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: user Id null or empty, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}

			OTPRepository oOTPRepository = new OTPRepository();

			OTP oDbOTP = oOTPRepository.getOTP(oOTPVerifyVM.id);

			if (oDbOTP == null) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: otp not found, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.getUserId().equals(oOTPVerifyVM.userId)) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: otp user id does not match, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.isValidated()) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: otp not validated, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}

			if (!oDbOTP.getOperation().equals(OTPOperations.CHANGE_EXPIRED_PASSWORD.name())) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: otp action not correct, user not authenticated");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}

			// Check if we have a user
			UserRepository oUserRepository = new UserRepository();
			User oUser = oUserRepository.getUser(oOTPVerifyVM.userId);
			
	    	
	    	// if the userid was not found, we check if the user tried to login using the email
	    	if (oUser == null && oOTPVerifyVM.userId.contains("@")) {
	    		oUser = oUserRepository.getUserByEmail(oOTPVerifyVM.userId);
	    	}			
			
			if (oUser == null) {
				RiseLog.warnLog("UserResource.verifyExpiredPasswordChange: user not found");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}
			
			PasswordChangeRequestRepository oPasswordChangeRequestRepository = new PasswordChangeRequestRepository();
			PasswordChangeRequest oChangeRequest = oPasswordChangeRequestRepository.getPasswordChangeRequestByOTPId(oOTPVerifyVM.id);

			oUser.setPassword(oChangeRequest.getPassword());
			oUser.setLastPasswordUpdateDate(DateUtils.getNowAsDouble());
			oOTPRepository.delete(oOTPVerifyVM.id);
			oUserRepository.updateUser(oUser);

			// Invalidate all the existing sessions of the user before creating the new one
			SessionRepository oSessionRepository = new SessionRepository();
			oSessionRepository.deleteSessionsByUserId(oUser.getUserId());

			// FIX: Automatically generate a new session so the user doesn't have to log in again!
			Session oSession = new Session();
			oSession.setLoginDate(DateUtils.getNowAsDouble());
			oSession.setLastTouch(DateUtils.getNowAsDouble());
			oSession.setToken(Utils.getRandomName());
			oSession.setUserId(oUser.getUserId());

			oSessionRepository.add(oSession);

			SessionTokenViewModel oSessionTokenViewModel = (SessionTokenViewModel) RiseViewModel.getFromEntity(SessionTokenViewModel.class.getName(), oSession);

			RiseLog.debugLog("UserResource.verifyExpiredPasswordChange: success, generating auto-login token.");
			return Response.ok(oSessionTokenViewModel).build();

		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.verifyPasswordChange: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("forget-password")
	public Response forgetPassword(@QueryParam("userId") String sUserId, @QueryParam("email") String sEmail) {
		try {
			ErrorViewModel oErrorViewModel = new ErrorViewModel(StringCodes.ERROR_API_USERID_NOT_FOUND.name(), Status.FORBIDDEN.getStatusCode());
			boolean bHasUserId = sUserId != null && !sUserId.isBlank();
			boolean bHasEmail = sEmail != null && !sEmail.isBlank();
			if (bHasUserId == bHasEmail) {
				RiseLog.warnLog("UserResource.forgetPassword: provide either user id or email");
				return Response.status(Status.BAD_REQUEST).build();
			}
			UserRepository oUserRepository = new UserRepository();
			User oUser;
			if (bHasEmail) {
				java.util.List<User> aoUsers = oUserRepository.getPasswordRecoveryUsersByEmail(sEmail.trim());
				if (aoUsers.size() > 1) {
					RiseLog.warnLog("UserResource.forgetPassword: ambiguous email, user id required");
					return Response.status(Status.CONFLICT).build();
				}
				oUser = aoUsers.isEmpty() ? null : aoUsers.get(0);
			} else {
				oUser = oUserRepository.getUser(sUserId.trim());
			}
			if (oUser == null || Utils.isNullOrEmpty(oUser.getUserId()) || Utils.isNullOrEmpty(oUser.getEmail())) {
				RiseLog.warnLog("UserResource.forgetPassword: account not found");
				return Response.status(Status.FORBIDDEN).entity(oErrorViewModel).build();
			}
			sUserId = oUser.getUserId();
			// Generate the Confirmation Code
			String sConfirmationCode = Utils.getRandomName();
			// save user confirmation code in Change email request
			ForgetPasswordRequest oForgetPasswordRequest = new ForgetPasswordRequest();
			oForgetPasswordRequest.setId(Utils.getRandomName());
			oForgetPasswordRequest.setConfirmationCode(sConfirmationCode);
			oForgetPasswordRequest.setUserId(sUserId);
			oForgetPasswordRequest.setCreatedAt(DateUtils.getNowAsDouble());
			// Set expiresAt to 24 hours from now
			double expiresAt = DateUtils.getNowAsDouble() + (24 * 60 * 60 * 1000); // 24 hours in milliseconds
			oForgetPasswordRequest.setExpiresAt(expiresAt);

			ForgetPasswordRequestRepository oForgetPasswordRequestRepository = new ForgetPasswordRequestRepository();
			oForgetPasswordRequestRepository.add(oForgetPasswordRequest);

			// Get localized title and message
			String sUserLanguage;
			String sDefaultLanguageCode = oUser.getDefaultLanguage(); // Get the language code once

			try {
				if(Utils.isNullOrEmpty(sDefaultLanguageCode)){
					sUserLanguage = Languages.EN.name();
				}else{
					sUserLanguage = Languages.valueOf(sDefaultLanguageCode.toUpperCase()).name();
				}
			} catch (IllegalArgumentException e) {
				RiseLog.debugLog("UserResource.forgetPassword: Invalid language code '" + sDefaultLanguageCode + "' found. Defaulting to English.");
				sUserLanguage = Languages.EN.name();
			}
			String sTitle = LangUtils.getLocalizedString(StringCodes.NOTIFICATIONS_FORGET_PASSWORD_TITLE.name(), sUserLanguage);
			String sMessage = LangUtils.getLocalizedString(StringCodes.NOTIFICATIONS_FORGET_PASSWORD_MESSAGE.name(), sUserLanguage);

			// Generate the confirmation Link: NOTE THIS MUST TARGET The CLIENT!!
			String sLink = RiseConfig.Current.security.forgetPasswordConfirm;
			//handle the case of the user id had spaces in between
			String encodedUserId = URLEncoder.encode(sUserId, StandardCharsets.UTF_8.toString());
			sLink += "?code=" + sConfirmationCode + "&userId=" + encodedUserId;

			// We replace the link in the message
			sMessage = sMessage.replace("%%LINK%%", sLink);

			// And we send an email to the user waiting for him to confirm!
			MailUtils.sendEmail(RiseConfig.Current.notifications.riseAdminMail, oUser.getEmail(), sTitle, sMessage,
					true);
			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.forgetPassword: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

	@POST
	@Path("confirm-forget-password")
	public Response confirmForgetPassword(ConfirmForgetPasswordViewModel oConfirmVM) {
		try {
			// Check we have VM
			if (oConfirmVM == null) {
				RiseLog.warnLog("AuthResource.confirmForgetPassword: confirm VM null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// Need user id
			if (Utils.isNullOrEmpty(oConfirmVM.userId)) {
				RiseLog.warnLog("AuthResource.confirmForgetPassword: user id null");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// And code
			if (Utils.isNullOrEmpty(oConfirmVM.confirmationCode)) {
				RiseLog.warnLog("AuthResource.confirmForgetPassword: confirmation code null");
				return Response.status(Status.BAD_REQUEST).build();
			}
			PasswordAuthentication oPasswordAuthentication = new PasswordAuthentication();
			// check the new password
			if (!oPasswordAuthentication.isValidPassword(oConfirmVM.password)) {
				RiseLog.warnLog("UserResource.confirmForgetPassword: password invalid");
				return Response.status(Status.BAD_REQUEST).build();
			}

			// The user should already be here
			UserRepository oUserRepository = new UserRepository();
			User oUser = oUserRepository.getUser(oConfirmVM.userId);

			if (oUser == null) {
				RiseLog.warnLog("AuthResource.confirmForgetPassword: cannot find user " + oConfirmVM.userId);
				return Response.status(Status.BAD_REQUEST).build();
			}

			ForgetPasswordRequestRepository oForgetPasswordRequestRepository = new ForgetPasswordRequestRepository();
			ForgetPasswordRequest oForgetPasswordRequest = oForgetPasswordRequestRepository
					.getForgetPasswordRequestByConfirmationCode(oConfirmVM.confirmationCode);
			// The confirmation code should be found or else it is used or did not send q
			// request at all
			if (oForgetPasswordRequest == null) {
				RiseLog.warnLog("AuthResource.confirmForgetPassword:  forget password request not found");
				return Response.status(Status.BAD_REQUEST).build();
			}
			// The confirmation code should be the same
			if (!oForgetPasswordRequest.getConfirmationCode().equals(oConfirmVM.confirmationCode)) {
				RiseLog.warnLog(
						"AuthResource.confirmForgetPassword: wrong confirmation code " + oConfirmVM.confirmationCode);
				return Response.status(Status.BAD_REQUEST).build();
			}
			// The confirmation code should be not expired
			double dNow = DateUtils.getNowAsDouble();
			if (oForgetPasswordRequest.getExpiresAt() <= dNow) {
				RiseLog.warnLog("AuthResource.confirmForgetPassword: confirmation code " + oConfirmVM.confirmationCode
						+ "expired ");
				return Response.status(Status.BAD_REQUEST).build();
			}

			oUser.setPassword(oPasswordAuthentication.hash(oConfirmVM.password.toCharArray()));
			oUser.setLastPasswordUpdateDate(DateUtils.getNowAsDouble());
			oUserRepository.updateUser(oUser);
			oForgetPasswordRequestRepository.delete(oForgetPasswordRequest.getId());
			
			// Invalidate all the existing sessions of the user
			SessionRepository oSessionRepository = new SessionRepository();
			oSessionRepository.deleteSessionsByUserId(oUser.getUserId());
			
			return Response.ok().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("UserResource.confirmForgetPassword: " + oEx);
			return Response.status(Status.INTERNAL_SERVER_ERROR).build();
		}
	}

}
