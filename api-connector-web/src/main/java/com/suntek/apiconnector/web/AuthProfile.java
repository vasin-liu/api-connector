package com.suntek.apiconnector.web;

import java.util.*;

/** Trusted declarations only. Resolved secrets never enter this configuration. */
record AuthProfile(Map<String, Credential> credentials, Set<String> headers,
                   Signature signature, Session session, SignedQuery signedQuery, boolean parkingDigest, boolean vehicleChallenge) {
    AuthProfile(Map<String, Credential> credentials, Set<String> headers, Signature signature, Session session) {
        this(credentials, headers, signature, session, null, false, false);
    }
    record SignedQuery(String key, String timestamp, String digest, Set<String> aliases) {
        SignedQuery {
            aliases = aliases == null ? Set.of() : Set.copyOf(aliases);
            var names = new HashSet<>(Set.of("baseUrl", "callId", "accessKey", "secretKey"));
            var fields = new ArrayList<>(List.of(key, timestamp, digest));
            fields.addAll(aliases);
            for (String name : fields) {
                if (!name.matches("[A-Za-z][A-Za-z0-9_]*") || !names.add(name))
                    throw new IllegalArgumentException("Invalid signed query name");
            }
        }

        String sign(Map<String,String> values, String client, String secret, Set<String> activeAliases) {
            if (!aliases.containsAll(activeAliases) || values.containsKey(key) || values.containsKey(digest)
                    || !Collections.disjoint(values.keySet(), aliases))
                throw new IllegalArgumentException("Reserved query parameter");
            var sorted = new TreeMap<>(values);
            sorted.put(key, client);
            activeAliases.forEach(name -> sorted.put(name, client));
            return com.suntek.apiconnector.runtime.pipeline.HmacSha256.hexUtf8(secret, String.join("", sorted.values()));
        }
    }

    record Credential(String property, String ref, boolean queryEncoded) {}
    record Signature(String header, Map<String,String> bindings, Map<String,String> checks, boolean canonicalGet, boolean eventHeaders, boolean metroHeaders) {}
    record Session(String loginPath, String businessPath, Map<String,String> loginFields,
                   String tokenHeader, boolean cookies, Set<String> identifiers, boolean resourceGrant, boolean directoryGrant, boolean fleetGrant, boolean privilegeGrant, boolean videoGrant) {
        Session {
            if (videoGrant && (privilegeGrant || fleetGrant || directoryGrant || resourceGrant || cookies
                    || !"x_auth_token".equals(tokenHeader) || !Set.of("platFlag").equals(identifiers)
                    || !loginFields.keySet().equals(Set.of("platFlag","password"))))
                throw new IllegalArgumentException("Invalid video account");
            if (privilegeGrant && (fleetGrant || resourceGrant || directoryGrant || cookies
                    || !"jwt-token".equals(tokenHeader) || !Set.of("username").equals(identifiers)
                    || !loginFields.keySet().equals(Set.of("username","password"))))
                throw new IllegalArgumentException("Invalid privilege grant");
            if (fleetGrant && (resourceGrant || directoryGrant || cookies || !"token".equals(tokenHeader)
                    || !loginFields.keySet().equals(Set.of("username","password"))))
                throw new IllegalArgumentException("Invalid fleet login");
            if (directoryGrant && (resourceGrant || cookies || !"Authorization".equals(tokenHeader)
                    || !loginFields.keySet().equals(Set.of("clientId","clientSecret"))))
                throw new IllegalArgumentException("Invalid directory grant");
            identifiers = identifiers == null ? Set.of() : Set.copyOf(identifiers);
            if (!loginFields.keySet().containsAll(identifiers) || identifiers.size() == loginFields.size())
                throw new IllegalArgumentException("Login requires at least one secret field");
        }
    }

    AuthProfile {
        credentials = credentials == null ? Map.of() : Map.copyOf(credentials);
        if (vehicleChallenge && (parkingDigest || signature != null || signedQuery != null || session != null
                || !credentials.keySet().equals(Set.of("dahuaUser","dahuaPass"))))
            throw new IllegalArgumentException("Invalid vehicle challenge");
        if (parkingDigest && (signature != null || signedQuery != null || session != null
                || !credentials.keySet().equals(Set.of("appSecret")) || credentials.get("appSecret").queryEncoded()))
            throw new IllegalArgumentException("Invalid parking digest profile");
        boolean bodyAlias = credentials.containsKey("bodyKey");
        if (bodyAlias && (signedQuery == null || !credentials.keySet().equals(Set.of("accessKey","secretKey","bodyKey"))
                || credentials.get("bodyKey").queryEncoded()
                || !credentials.get("bodyKey").property().equals(credentials.get("accessKey").property())))
            throw new IllegalArgumentException("Invalid body key alias");
        if (signedQuery != null && (signature != null || session != null
                || (!bodyAlias && !credentials.keySet().equals(Set.of("accessKey", "secretKey")))
                || !credentials.get("accessKey").queryEncoded() || credentials.get("secretKey").queryEncoded()))
            throw new IllegalArgumentException("Invalid sorted query credentials");
        var refs = new HashSet<String>();
        for (var credential : credentials.values()) {
            if (credential.property().isBlank() || credential.ref().isBlank() || !refs.add(credential.ref()))
                throw new IllegalArgumentException("Invalid credential declaration");
        }
        var names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        if (signature != null) {
            if (session != null || credentials.isEmpty() || !signature.bindings.containsKey(signature.header)
                    || signature.checks.isEmpty()) throw new IllegalArgumentException("Invalid signature contract");
            names.addAll(signature.bindings.keySet());
        } else if (session != null) {
            if (session.loginFields.isEmpty() || !credentials.isEmpty()
                    || session.tokenHeader.equalsIgnoreCase("Content-Type"))
                throw new IllegalArgumentException("Invalid login contract");
            names.add("Content-Type");
            names.add(session.tokenHeader);
        } else {
            names.addAll(Objects.requireNonNull(headers));
        }
        for (String name : names) {
            boolean platformHeader = (credentials.containsKey("platformDigest") || session != null && session.videoGrant()) && name.equalsIgnoreCase("x_auth_token");
            if (!platformHeader && !name.matches("[A-Za-z0-9-]+") || Set.of("host","connection","transfer-encoding","content-length",
                    "cookie","x-internal-call","proxy-authorization").contains(name.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Forbidden outbound header");
        }
        if (session != null && session.cookies) names.add("Cookie");
        headers = Collections.unmodifiableSet(names);
    }
}
