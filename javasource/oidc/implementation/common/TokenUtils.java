package oidc.implementation.common;

import com.mendix.core.Core;
import com.mendix.logging.ILogNode;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.util.JSONObjectUtils;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.jwt.SignedJWT;

import java.text.ParseException;
import java.util.List;

public final class TokenUtils {

    private static final ILogNode LOG = Core.getLogger(Constants.LOG_NODE);

    public static JWT parseJWTFromString(final String encodedJWT) throws ParseException {
        if (encodedJWT == null || encodedJWT.trim().isEmpty()) {
            throw new IllegalArgumentException("encodedJWT cannot be empty");
        }
        return JWTParser.parse(encodedJWT);
    }

    public static String getClaimValueAsString(final String encodedJWT, final String claimName) throws ParseException {
        return parseJWTFromString(encodedJWT).getJWTClaimsSet().getStringClaim(claimName);
    }

    public static List<String> getClaimValueAsStringArray(final String encodedJWT, final String claimName) throws ParseException {
        return JSONObjectUtils.getStringList(parseJWTFromString(encodedJWT).getJWTClaimsSet().getClaims(), claimName);
    }

    public static List<String> getAudiences(final String encodedJWT) throws ParseException {
        return parseJWTFromString(encodedJWT).getJWTClaimsSet().getAudience();
    }

    public static boolean isAudienceValid(final String encodedJWT, final String expectedAudience) throws ParseException {
        return isAudienceValid(parseJWTFromString(encodedJWT).getJWTClaimsSet(), expectedAudience);
    }

    public static boolean isAudienceValid(final JWTClaimsSet claimsSet, final String expectedAudience) {
        if (expectedAudience == null || expectedAudience.isBlank()) {
            return false;
        }
        final List<String> audiences = claimsSet.getAudience();
        if (audiences == null || audiences.isEmpty()) {
            LOG.error("Audience validation failed. Expected: " + expectedAudience + ", Actual: (no aud claim)");
            return false;
        }
        // Support comma-separated expected audiences
        String[] expectedValues = expectedAudience.split(",");
        for (String expected : expectedValues) {
            if (audiences.contains(expected.trim())) {
                return true;
            }
        }
        LOG.error("Audience validation failed. Expected: " + expectedAudience + ", Actual: " + audiences);
        return false;
    }


    public static String getDecodedPayload(final String encodedJWT) throws ParseException {
        return parseJWTFromString(encodedJWT).getJWTClaimsSet().toString(true);
    }

    public static JWTClaimsSet getClaimsSet(final String encodedJWT) throws ParseException {
        return parseJWTFromString(encodedJWT).getJWTClaimsSet();
    }


    public static String createSignedJWTString(final JWSAlgorithm algorithm, final JWK jwk,final List<String> audiances ,final oidc.proxies.JWT jwt) throws JOSEException {

        SignedJWT signedJWT = createSignedJWT(jwt.getkid(), algorithm, getJWSSigner(algorithm,jwk), generateJWTClaimsSet(audiances, jwt));
        return signedJWT.serialize();
    }

    public static SignedJWT createSignedJWT(final String kid,final JWSAlgorithm algorithm,final JWSSigner signer, final JWTClaimsSet claimsSet) throws JOSEException {
        final JWSHeader header = new JWSHeader
                .Builder(algorithm)
                .keyID(kid)
                .build();
        final SignedJWT signedJWT = new SignedJWT(header, claimsSet);
        signedJWT.sign(signer);
        return signedJWT;
    }


    private static JWTClaimsSet generateJWTClaimsSet(final List<String> auds,final oidc.proxies.JWT jwt) {
        final JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder();
        if (jwt.getexp() != null) builder.expirationTime(jwt.getexp());
        if (jwt.getiss() != null && !jwt.getiss().isBlank()) builder.issuer(jwt.getiss());
        if (jwt.getjti() != null && !jwt.getjti().isBlank()) builder.jwtID(jwt.getjti());
        if (jwt.getsub() != null && !jwt.getsub().isBlank()) builder.subject(jwt.getsub());
        if (!auds.isEmpty()) builder.audience(auds);
        return builder.build();
    }


    private static JWSSigner getJWSSigner(final JWSAlgorithm jwsAlgorithm, final JWK jwkObj) throws JOSEException {

        if (jwkObj instanceof ECKey && JWSAlgorithm.Family.EC.contains(jwsAlgorithm)) {
            return new ECDSASigner((ECKey) jwkObj);
        } else if (jwkObj instanceof RSAKey && JWSAlgorithm.Family.RSA.contains(jwsAlgorithm)) {
            return new RSASSASigner((RSAKey) jwkObj);
        } else {
            throw new JOSEException("Unsupported JWK type or algorithm: " + jwkObj.getKeyType() + ", " + jwsAlgorithm);
        }
    }

}