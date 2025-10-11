package com.function.graphqlbodega;

import com.microsoft.azure.functions.*;
import com.microsoft.azure.functions.annotation.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import graphql.ExecutionInput;
import graphql.GraphQL;
import graphql.schema.GraphQLSchema;
import graphql.schema.idl.RuntimeWiring;
import graphql.schema.idl.SchemaGenerator;
import graphql.schema.idl.SchemaParser;
import graphql.schema.idl.TypeRuntimeWiring;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class FunctionGraphQLBodegas {
  private static final ObjectMapper MAPPER = new ObjectMapper();
  private static final GraphQL GRAPHQL;
  private static final DaoBodega DAO = new DaoBodega();

  static {
    try (InputStream is = FunctionGraphQLBodegas.class.getClassLoader()
            .getResourceAsStream("schema-bodegas.graphqls")) {
      String sdl = new String(is.readAllBytes(), StandardCharsets.UTF_8);

      RuntimeWiring wiring = RuntimeWiring.newRuntimeWiring()
        .type(TypeRuntimeWiring.newTypeWiring("Query")
          .dataFetcher("bodegas", env -> DAO.list(
              env.getArgumentOrDefault("page", 0),
              env.getArgumentOrDefault("size", 50)))
          .dataFetcher("bodega", env ->
              DAO.findById(Long.parseLong(env.getArgument("id"))))
        )
        .type(TypeRuntimeWiring.newTypeWiring("Mutation")
          .dataFetcher("createBodega", env -> {
            Map<String, Object> in = env.getArgument("input");
            return DAO.create(
              (String) in.get("nombre"),
              (String) in.get("direccion"),
              (String) in.get("activo"));
          })
          .dataFetcher("updateBodega", env -> {
            Map<String, Object> in = env.getArgument("input");
            return DAO.update(
              Long.parseLong(env.getArgument("id")),
              (String) in.get("nombre"),
              (String) in.get("direccion"),
              (String) in.get("activo"));
          })
          .dataFetcher("softDeleteBodega", env ->
              DAO.softDelete(Long.parseLong(env.getArgument("id"))))
        ).build();

      GraphQLSchema schema = new SchemaGenerator()
          .makeExecutableSchema(new SchemaParser().parse(sdl), wiring);
      GRAPHQL = GraphQL.newGraphQL(schema).build();

      OracleWallet.init();
    } catch (Exception e) {
      throw new RuntimeException("GraphQL init error", e);
    }
  }

  @FunctionName("graphql-bodegas")
  public HttpResponseMessage run(
      @HttpTrigger(name = "req", methods = {HttpMethod.POST},
                   authLevel = AuthorizationLevel.ANONYMOUS)
      HttpRequestMessage<String> request,
      final ExecutionContext context) {

    try {
      Map<String, Object> body = MAPPER.readValue(
          request.getBody(),
          new TypeReference<Map<String, Object>>() {}
      );

      Object varsObj = body.get("variables");
      @SuppressWarnings("unchecked")
      Map<String, Object> variables = (varsObj instanceof Map)
          ? (Map<String, Object>) varsObj
          : Map.of();

      ExecutionInput input = ExecutionInput.newExecutionInput()
          .query((String) body.get("query"))
          .operationName((String) body.get("operationName"))
          .variables(variables)
          .build();

      Map<String, Object> result = GRAPHQL.execute(input).toSpecification();
      return request.createResponseBuilder(HttpStatus.OK)
          .header("Content-Type", "application/json")
          .body(result)
          .build();

    } catch (Exception e) {
      context.getLogger().severe("GraphQL error: " + e.getMessage());
      return request.createResponseBuilder(HttpStatus.INTERNAL_SERVER_ERROR)
          .body(Map.of("error", e.getMessage()))
          .build();
    }
  }
}
