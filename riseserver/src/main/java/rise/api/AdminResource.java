package rise.api;

import org.bson.Document;
import org.bson.types.ObjectId;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import rise.Rise;
import rise.lib.business.User;
import rise.lib.business.UserRole;
import rise.lib.data.AdminRepository;
import rise.lib.utils.Utils;
import rise.lib.utils.log.RiseLog;
import rise.lib.viewmodels.AreaCreationPermissionViewModel;

@Path("admin")
@Produces(MediaType.APPLICATION_JSON)
public class AdminResource {
	private User requireAdmin(String sSessionId) {
		User oUser = Rise.getUserFromSession(sSessionId);
		if (oUser == null) {
			RiseLog.warnLog("AdminResource: invalid session");
			throw new WebApplicationException(Status.UNAUTHORIZED);
		}
		if (oUser.getRole() != UserRole.RISE_ADMIN) {
			RiseLog.warnLog("AdminResource: denied non-super-admin request");
			throw new WebApplicationException(Status.FORBIDDEN);
		}
		return oUser;
	}

	private Response list(String sSessionId, int iPage, int iPageSize, boolean bUsers) {
		requireAdmin(sSessionId);
		if (iPage < 0 || iPageSize < 1 || iPageSize > 100 || iPage > Integer.MAX_VALUE / iPageSize) {
			RiseLog.warnLog("AdminResource.list: invalid pagination");
			return Response.status(Status.BAD_REQUEST).build();
		}
		try {
			return Response.ok(new AdminRepository().list(bUsers ? "users" : "organizations", iPage, iPageSize, bUsers)).build();
		} catch (Exception oEx) {
			RiseLog.errorLog("AdminResource.list: error", oEx);
			return Response.serverError().build();
		}
	}

	@GET @Path("users")
	public Response users(@HeaderParam("x-session-token") String sSessionId,
			@QueryParam("page") @DefaultValue("0") int iPage,
			@QueryParam("pageSize") @DefaultValue("25") int iPageSize) {
		return list(sSessionId, iPage, iPageSize, true);
	}

	@GET @Path("organizations")
	public Response organizations(@HeaderParam("x-session-token") String sSessionId,
			@QueryParam("page") @DefaultValue("0") int iPage,
			@QueryParam("pageSize") @DefaultValue("25") int iPageSize) {
		return list(sSessionId, iPage, iPageSize, false);
	}

	@DELETE @Path("users/{id}")
	public Response deleteUser(@HeaderParam("x-session-token") String sSessionId, @PathParam("id") String sId) {
		User oAdmin = requireAdmin(sSessionId);
		if (!ObjectId.isValid(sId)) {
			RiseLog.warnLog("AdminResource.deleteUser: invalid id");
			return Response.status(Status.BAD_REQUEST).build();
		}
		try {
			AdminRepository oRepository = new AdminRepository();
			Document oUser = oRepository.getUser(sId);
			if (oUser == null) {
				RiseLog.warnLog("AdminResource.deleteUser: user not found");
				return Response.status(Status.NOT_FOUND).build();
			}
			if (UserRole.RISE_ADMIN.name().equals(oUser.getString("role"))) {
				RiseLog.warnLog("AdminResource.deleteUser: protected super-admin");
				return Response.status(Status.FORBIDDEN).build();
			}
			if (!oRepository.deleteUser(oUser)) {
				RiseLog.warnLog("AdminResource.deleteUser: record changed");
				return Response.status(Status.CONFLICT).build();
			}
			RiseLog.infoLog("AdminResource.deleteUser: " + oAdmin.getUserId() + " deleted user record " + sId);
			return Response.noContent().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("AdminResource.deleteUser: error", oEx);
			return Response.serverError().build();
		}
	}

	@DELETE @Path("organizations/{id}")
	public Response deleteOrganization(@HeaderParam("x-session-token") String sSessionId, @PathParam("id") String sId) {
		User oAdmin = requireAdmin(sSessionId);
		if (Utils.isNullOrEmpty(sId)) {
			RiseLog.warnLog("AdminResource.deleteOrganization: invalid id");
			return Response.status(Status.BAD_REQUEST).build();
		}
		try {
			AdminRepository oRepository = new AdminRepository();
			if (!oRepository.organizationExists(sId)) {
				RiseLog.warnLog("AdminResource.deleteOrganization: organization not found");
				return Response.status(Status.NOT_FOUND).build();
			}
			if (!oRepository.isOrganizationEmpty(sId)) {
				RiseLog.warnLog("AdminResource.deleteOrganization: organization is not empty");
				return Response.status(Status.CONFLICT).build();
			}
			if (!oRepository.deleteOrganization(sId)) {
				RiseLog.warnLog("AdminResource.deleteOrganization: record changed");
				return Response.status(Status.CONFLICT).build();
			}
			RiseLog.infoLog("AdminResource.deleteOrganization: " + oAdmin.getUserId() + " deleted organization " + sId);
			return Response.noContent().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("AdminResource.deleteOrganization: error", oEx);
			return Response.serverError().build();
		}
	}

	@PUT @Path("organizations/{id}/area-creation")
	@Consumes(MediaType.APPLICATION_JSON)
	public Response updateAreaCreation(@HeaderParam("x-session-token") String sSessionId,
			@PathParam("id") String sId, AreaCreationPermissionViewModel oPermission) {
		User oAdmin = requireAdmin(sSessionId);
		if (Utils.isNullOrEmpty(sId) || oPermission == null || oPermission.canCreateArea == null) {
			RiseLog.warnLog("AdminResource.updateAreaCreation: organization id and boolean permission required");
			return Response.status(Status.BAD_REQUEST).build();
		}
		try {
			if (!new AdminRepository().updateAreaCreation(sId, oPermission.canCreateArea)) {
				RiseLog.warnLog("AdminResource.updateAreaCreation: organization not found");
				return Response.status(Status.NOT_FOUND).build();
			}
			RiseLog.infoLog("AdminResource.updateAreaCreation: " + oAdmin.getUserId()
					+ " set organization " + sId + " canCreateArea=" + oPermission.canCreateArea);
			return Response.noContent().build();
		} catch (Exception oEx) {
			RiseLog.errorLog("AdminResource.updateAreaCreation: error", oEx);
			return Response.serverError().build();
		}
	}
}
