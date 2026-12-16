package br.com.gradechecker.adapter.inbound.http.routes;

import br.com.gradechecker.adapter.inbound.http.Call;
import br.com.gradechecker.adapter.inbound.http.Maps;
import br.com.gradechecker.adapter.inbound.http.Response;
import br.com.gradechecker.adapter.inbound.http.Router;
import br.com.gradechecker.core.application.ClassroomManagement;
import br.com.gradechecker.core.application.ClassroomManagement.MilestoneDates;
import br.com.gradechecker.core.application.GroupManagement;
import br.com.gradechecker.core.group.Classroom;
import br.com.gradechecker.core.period.Milestones;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static br.com.gradechecker.adapter.inbound.http.Router.Access.admin;

/** Classes (capability serverless-classes-api), administrators only: list, create, edit, archive and restore. */
public final class ClassroomRoutes {

    static final String FORBIDDEN = "Only administrators can manage classes.";

    private static final Logger logger = LogManager.getLogger(ClassroomRoutes.class);

    private final ClassroomManagement classes;
    private final GroupManagement groups;

    public ClassroomRoutes(ClassroomManagement classes, GroupManagement groups) {
        this.classes = classes;
        this.groups = groups;
    }

    public void register(Router router) {
        Router.Access classesAdmin = admin("FORBIDDEN", FORBIDDEN);
        router.get("/api/classes", classesAdmin, this::list)
                .post("/api/classes", classesAdmin, this::create)
                .put("/api/classes/{id}", classesAdmin, this::update)
                .post("/api/classes/{id}/archive", classesAdmin, call -> archiveOrRestore(call, true))
                .post("/api/classes/{id}/restore", classesAdmin, call -> archiveOrRestore(call, false));
    }

    private Response list(Call call) {
        Map<Long, Integer> count = groups.groupsPerClass();
        List<Object> rows = new ArrayList<>();
        for (Classroom c : classes.all()) rows.add(row(c, count));
        return Response.ok(Maps.of("classes", rows));
    }

    private Response create(Call call) {
        Classroom created = classes.create(call.request().string("name"), milestones(call));
        logger.info("Class {} ({}) created by {}", created.getId(), created.getName(), call.login());
        return Response.ok(row(created, Map.of()));
    }

    private Response update(Call call) {
        Classroom edited = classes.update(GroupRoutes.id(call), call.request().string("name"), milestones(call));
        logger.info("Class {} ({}) edited by {}", edited.getId(), edited.getName(), call.login());
        return Response.ok(row(edited, groups.groupsPerClass()));
    }

    private Response archiveOrRestore(Call call, boolean archive) {
        long id = GroupRoutes.id(call);
        Classroom changed = archive ? classes.archive(id) : classes.restore(id);
        logger.info("Class {} {} by {}", id, archive ? "archived" : "restored", call.login());
        return Response.ok(row(changed, groups.groupsPerClass()));
    }

    private static Map<String, Object> row(Classroom c, Map<Long, Integer> count) {
        List<Object> milestones = new ArrayList<>();
        for (Milestones.Milestone m : c.getMilestones().getAll()) {
            milestones.add(Maps.of("number", m.getNumber(),
                    "start", m.isConfigured() ? m.getStartDate().toString() : null,
                    "end", m.isConfigured() ? m.getEndDate().toString() : null));
        }
        return Maps.of("id", c.getId(), "name", c.getName(), "milestones", milestones,
                "groups", count.getOrDefault(c.getId(), 0),
                "archivedOn", c.isArchived() ? GroupRoutes.day(c.getArchivedAt(), c.getMilestones().getZone()) : null);
    }

    /** "milestones": [{ number, start, end }] of the body; anything else is left out (the milestone is not configured). */
    private static List<MilestoneDates> milestones(Call call) {
        List<MilestoneDates> dates = new ArrayList<>();
        JsonElement list = call.request().json().get("milestones");
        if (list == null || !list.isJsonArray()) return dates;
        for (JsonElement e : list.getAsJsonArray()) {
            if (!e.isJsonObject()) continue;
            JsonObject m = e.getAsJsonObject();
            String number = text(m, "number");
            if (number != null && number.matches("[1-9]")) dates.add(new MilestoneDates(Integer.parseInt(number), text(m, "start"), text(m, "end")));
        }
        return dates;
    }

    private static String text(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value == null || !value.isJsonPrimitive() ? null : value.getAsString();
    }
}
