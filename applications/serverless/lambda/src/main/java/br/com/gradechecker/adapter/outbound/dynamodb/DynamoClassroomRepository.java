package br.com.gradechecker.adapter.outbound.dynamodb;

import br.com.gradechecker.core.group.Classroom;
import br.com.gradechecker.core.period.Milestones;
import br.com.gradechecker.core.port.ClassroomRepository;

import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;
import software.amazon.awssdk.services.dynamodb.model.GetItemRequest;
import software.amazon.awssdk.services.dynamodb.model.Put;
import software.amazon.awssdk.services.dynamodb.model.PutItemRequest;
import software.amazon.awssdk.services.dynamodb.model.QueryRequest;
import software.amazon.awssdk.services.dynamodb.model.ReturnValue;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItem;
import software.amazon.awssdk.services.dynamodb.model.TransactWriteItemsRequest;
import software.amazon.awssdk.services.dynamodb.model.TransactionCanceledException;
import software.amazon.awssdk.services.dynamodb.model.UpdateItemRequest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static br.com.gradechecker.adapter.outbound.dynamodb.DynamoClient.n;
import static br.com.gradechecker.adapter.outbound.dynamodb.DynamoClient.s;

/**
 * Classes in the data table (capability serverless-dynamodb-data):
 * <ul>
 *   <li>{@code CLASSES / CLASS#0000000001}: id, name, m1Start, m1End ... m3End (yyyy-MM-dd), archivedAt;</li>
 *   <li>{@code COUNTER / CLASS}: next class id.</li>
 * </ul>
 * The first class (id 1) is created on the first read, with the name and the dates of milestones.properties; the groups
 * stored before the classes existed belong to it.
 */
public class DynamoClassroomRepository implements ClassroomRepository {

    /** Class of the groups stored without a class. */
    public static final long INITIAL_ID = 1;

    private static final String CLASSES = "CLASSES";

    private final DynamoClient dynamo;
    private final String initialName;
    private final Milestones initialMilestones;

    /** @param initialMilestones dates of the first class; their zone is the zone of every class */
    public DynamoClassroomRepository(DynamoClient dynamo, String initialName, Milestones initialMilestones) {
        this.dynamo = dynamo;
        this.initialName = initialName;
        this.initialMilestones = initialMilestones;
    }

    private static Map<String, AttributeValue> key(String pk, String sk) {
        Map<String, AttributeValue> key = new HashMap<>();
        key.put("PK", s(pk));
        key.put("SK", s(sk));
        return key;
    }

    private static Map<String, AttributeValue> classKey(long id) {
        return key(CLASSES, String.format("CLASS#%010d", id));
    }

    @Override
    public List<Classroom> findAll() {
        List<Classroom> classes = read();
        if (!classes.isEmpty()) return classes;
        createInitial();
        return read();
    }

    private List<Classroom> read() {
        List<Classroom> classes = new ArrayList<>();
        QueryRequest query = QueryRequest.builder().tableName(dynamo.dataTable())
                .keyConditionExpression("PK = :pk").expressionAttributeValues(Map.of(":pk", s(CLASSES)))
                .consistentRead(true).build();
        dynamo.client().queryPaginator(query).items().forEach(item -> classes.add(toClassroom(item)));
        return classes;
    }

    @Override
    public Classroom find(long id) {
        Classroom found = readOne(id);
        if (found != null || id != INITIAL_ID) return found;
        createInitial();
        return readOne(id);
    }

    private Classroom readOne(long id) {
        Map<String, AttributeValue> item = dynamo.client().getItem(GetItemRequest.builder().tableName(dynamo.dataTable())
                .key(classKey(id)).consistentRead(true).build()).item();
        return item == null || item.isEmpty() ? null : toClassroom(item);
    }

    /** Class 1 and the counter in one transaction: with simultaneous calls only one is stored. */
    private void createInitial() {
        Map<String, AttributeValue> counter = key("COUNTER", "CLASS");
        counter.put("value", n(INITIAL_ID));
        try {
            dynamo.client().transactWriteItems(TransactWriteItemsRequest.builder().transactItems(
                    put(item(INITIAL_ID, initialName, initialMilestones)), put(counter)).build());
        } catch (TransactionCanceledException e) {
            // created meanwhile by another call (or being created: the next read finds it)
            if (readOne(INITIAL_ID) == null) throw e;
        }
    }

    private TransactWriteItem put(Map<String, AttributeValue> item) {
        return TransactWriteItem.builder().put(Put.builder().tableName(dynamo.dataTable()).item(item)
                .conditionExpression("attribute_not_exists(PK)").build()).build();
    }

    @Override
    public Classroom create(String name, Milestones milestones) {
        find(INITIAL_ID);                                   // id 1 is always the first class
        Map<String, AttributeValue> updated = dynamo.client().updateItem(UpdateItemRequest.builder()
                .tableName(dynamo.dataTable()).key(key("COUNTER", "CLASS"))
                .updateExpression("ADD #value :one").expressionAttributeNames(Map.of("#value", "value"))
                .expressionAttributeValues(Map.of(":one", n(1))).returnValues(ReturnValue.UPDATED_NEW).build()).attributes();
        long id = DynamoClient.num(updated, "value", 0);
        dynamo.client().putItem(PutItemRequest.builder().tableName(dynamo.dataTable()).item(item(id, name, milestones))
                .conditionExpression("attribute_not_exists(PK)").build());
        return new Classroom(id, name, milestones, null);
    }

    /** The whole item is replaced; the condition keeps an archived class as it is. */
    @Override
    public boolean update(long id, String name, Milestones milestones) {
        try {
            dynamo.client().putItem(PutItemRequest.builder().tableName(dynamo.dataTable()).item(item(id, name, milestones))
                    .conditionExpression("attribute_exists(PK) AND attribute_not_exists(archivedAt)").build());
            return true;
        } catch (ConditionalCheckFailedException e) {
            return false;
        }
    }

    @Override
    public boolean archive(long id) {
        return change(id, "SET archivedAt = :now", "attribute_exists(PK) AND attribute_not_exists(archivedAt)",
                Map.of(":now", n(Instant.now().getEpochSecond())));
    }

    @Override
    public boolean restore(long id) {
        return change(id, "REMOVE archivedAt", "attribute_exists(archivedAt)", null);
    }

    private boolean change(long id, String update, String condition, Map<String, AttributeValue> values) {
        try {
            UpdateItemRequest.Builder request = UpdateItemRequest.builder().tableName(dynamo.dataTable()).key(classKey(id))
                    .updateExpression(update).conditionExpression(condition);
            if (values != null) request.expressionAttributeValues(values);
            dynamo.client().updateItem(request.build());
            return true;
        } catch (ConditionalCheckFailedException e) {
            return false;
        }
    }

    private static Map<String, AttributeValue> item(long id, String name, Milestones milestones) {
        Map<String, AttributeValue> item = classKey(id);
        item.put("id", n(id));
        item.put("name", s(name));
        for (Milestones.Milestone m : milestones.getAll()) {
            if (!m.isConfigured()) continue;
            item.put(m.getKey() + "Start", s(m.getStartDate().toString()));
            item.put(m.getKey() + "End", s(m.getEndDate().toString()));
        }
        return item;
    }

    private Classroom toClassroom(Map<String, AttributeValue> item) {
        LocalDate[] dates = new LocalDate[Milestones.COUNT * 2];
        for (int i = 0; i < dates.length; i++) {
            String value = DynamoClient.str(item, "m" + (i / 2 + 1) + (i % 2 == 0 ? "Start" : "End"));
            dates[i] = value == null ? null : LocalDate.parse(value);
        }
        long archivedAt = DynamoClient.num(item, "archivedAt", -1);
        return new Classroom(DynamoClient.num(item, "id", 0), DynamoClient.str(item, "name"),
                Milestones.ofDates(initialMilestones.getZone(), dates), archivedAt < 0 ? null : Instant.ofEpochSecond(archivedAt));
    }
}
