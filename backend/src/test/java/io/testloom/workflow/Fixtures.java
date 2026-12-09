package io.testloom.workflow;

/** Model replies for the analyst flow: a small leave-request system with two modules. */
final class Fixtures {

    private Fixtures() {
    }

    static final String SRS = """
        3.1 An employee submits a leave request for 1 to 20 working days.
        3.2 A manager approves or rejects a pending request. A decided request cannot be decided again.
        """;

    static String fn(String id, String name) {
        return """
            {"id":"%s","name":"%s","description":"The system lets the actor %s.","actor":"Employee","sourceRef":"3.1","businessRules":["1 to 20 working days"]}"""
            .formatted(id, name, name.toLowerCase());
    }

    /** Ids are "new" or repeated on purpose: the server numbers them. */
    static final String ANALYSIS = """
        {"summary":"A leave system for employees and managers.","modules":[
          {"id":"new","name":"Leave requests","description":"Asking for leave","features":[
            {"id":"new","name":"Submit leave","description":"Employee asks for days off","priority":"HIGH","functionalities":[%s,%s]}]},
          {"id":"new","name":"Approvals","description":"Deciding on requests","features":[
            {"id":"new","name":"Decide on a request","description":"Manager decides","priority":"MEDIUM","functionalities":[%s]}]}],
         "openQuestions":["Who decides when the manager is on leave?"]}"""
        .formatted(fn("new", "Submit a request"), fn("new", "Refuse an out-of-range request"), fn("new", "Approve or reject a request"));

    /** The analysis after comment C1 on FEAT-2 asked for a separate reject functionality. */
    static final String ANALYSIS_REVISED = """
        {"document":{"summary":"A leave system for employees and managers.","modules":[
          {"id":"MOD-1","name":"Leave requests","description":"Asking for leave","features":[
            {"id":"FEAT-1","name":"Submit leave","description":"Employee asks for days off","priority":"HIGH","functionalities":[%s,%s]}]},
          {"id":"MOD-2","name":"Approvals","description":"Deciding on requests","features":[
            {"id":"FEAT-2","name":"Decide on a request","description":"Manager decides","priority":"HIGH","functionalities":[%s,%s]}]}],
         "openQuestions":[]},
         "resolutions":[{"comment":"C1","change":"Split approve and reject into two functionalities and raised the priority."}]}"""
        .formatted(fn("FN-1", "Submit a request"), fn("FN-2", "Refuse an out-of-range request"), fn("FN-3", "Approve a request"),
            fn("new", "Reject a request"));

    static final String HEADER = """
        {"objective":"Show leave can be requested and decided.","scope":"Leave requests and approvals.","approach":"System tests, HIGH first.",
         "entryCriteria":["The analysis is approved"],"exitCriteria":["Every HIGH case passed"]}""";

    static String testCase(String title, String type, String... fns) {
        return """
            {"id":"new","title":"%s","functionalityIds":["%s"],"type":"%s","priority":"HIGH","preconditions":"Signed in as an employee",
             "testData":"5 days","steps":[{"action":"Submit the request","expected":"The request shows as Pending"}]}"""
            .formatted(title, String.join("\",\"", fns), type);
    }

    static String suites(String feature, String... cases) {
        return "{\"suites\":[{\"id\":\"new\",\"featureId\":\"" + feature + "\",\"name\":\"Suite for " + feature
            + "\",\"description\":\"\",\"cases\":[" + String.join(",", cases) + "]}]}";
    }
}
