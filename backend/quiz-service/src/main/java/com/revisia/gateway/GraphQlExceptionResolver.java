package com.revisia.gateway;

import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.stereotype.Component;

import com.revisia.common.ApiException;

import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.DataFetchingEnvironment;

/** Traduit les erreurs métier en erreurs GraphQL lisibles (au lieu d'un INTERNAL_ERROR opaque). */
@Component
public class GraphQlExceptionResolver extends DataFetcherExceptionResolverAdapter {

    @Override
    protected GraphQLError resolveToSingleError(Throwable ex, DataFetchingEnvironment env) {
        if (!(ex instanceof ApiException api)) {
            return null; // traitement par défaut
        }
        ErrorType type = switch (api.getStatus()) {
            case NOT_FOUND -> ErrorType.NOT_FOUND;
            case FORBIDDEN -> ErrorType.FORBIDDEN;
            case UNAUTHORIZED -> ErrorType.UNAUTHORIZED;
            default -> ErrorType.BAD_REQUEST;
        };
        return GraphqlErrorBuilder.newError(env).errorType(type).message(api.getMessage()).build();
    }
}
