package rise.lib.data;

import org.bson.Document;
import org.bson.types.ObjectId;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import rise.lib.business.UserRole;
import rise.lib.utils.Utils;
import rise.lib.viewmodels.AdminPageViewModel;
import rise.lib.config.RiseConfig;

public class AdminRepository extends MongoRepository {
	public AdminPageViewModel list(String sCollection, int iPage, int iPageSize, boolean bUsers) {
		AdminPageViewModel oPage = new AdminPageViewModel();
		oPage.total = getCollection(sCollection).countDocuments();
		String[] asFields = bUsers
				? new String[] {"userId", "email", "name", "surname", "role", "organizationId"}
				: new String[] {"id", "name", "country", "city", "canCreateArea"};
		for (Document oDocument : getCollection(sCollection).find()
				.projection(Projections.include(asFields)).sort(Sorts.ascending("_id"))
				.skip(iPage * iPageSize).limit(iPageSize)) {
			if (bUsers) oDocument.put("id", oDocument.getObjectId("_id").toHexString());
			else if (oDocument.get("canCreateArea") == null) {
				oDocument.put("canCreateArea", RiseConfig.Current.security.activateSubscriptions);
			}
			oDocument.remove("_id");
			oPage.items.add(oDocument);
		}
		return oPage;
	}

	public Document getUser(String sId) {
		return getCollection("users").find(Filters.eq("_id", new ObjectId(sId))).first();
	}

	public boolean organizationExists(String sId) {
		return getCollection("organizations").countDocuments(Filters.eq("id", sId)) > 0;
	}

	public boolean isOrganizationEmpty(String sId) {
		for (String sCollection : new String[] {"users", "areas", "subscriptions", "widget_infos"}) {
			if (getCollection(sCollection).countDocuments(Filters.eq("organizationId", sId)) > 0) return false;
		}
		return true;
	}

	public boolean deleteOrganization(String sId) {
		return getCollection("organizations").deleteOne(Filters.eq("id", sId)).getDeletedCount() == 1;
	}

	public boolean updateAreaCreation(String sId, boolean bCanCreateArea) {
		return getCollection("organizations").updateOne(Filters.eq("id", sId),
				new Document("$set", new Document("canCreateArea", bCanCreateArea))).getMatchedCount() == 1;
	}

	public boolean deleteUser(Document oUser) {
		if (UserRole.RISE_ADMIN.name().equals(oUser.getString("role"))) return false;
		String sUserId = oUser.getString("userId");
		if (!Utils.isNullOrEmpty(sUserId)) {
			getCollection("sessions").deleteMany(Filters.eq("userId", sUserId));
			getCollection("userresourcepermissions").deleteMany(Filters.or(
					Filters.eq("ownerId", sUserId), Filters.eq("userId", sUserId)));
			getCollection("areas").updateMany(Filters.eq("fieldOperators", sUserId),
					new Document("$pull", new Document("fieldOperators", sUserId)));
		}
		return getCollection("users").deleteOne(Filters.and(Filters.eq("_id", oUser.getObjectId("_id")),
				Filters.ne("role", UserRole.RISE_ADMIN.name()))).getDeletedCount() == 1;
	}
}
