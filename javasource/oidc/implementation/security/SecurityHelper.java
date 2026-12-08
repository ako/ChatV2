package oidc.implementation.security;

import com.mendix.core.Core;
import com.mendix.core.CoreException;
import com.mendix.logging.ILogNode;
import com.mendix.systemwideinterfaces.core.IContext;
import com.mendix.systemwideinterfaces.core.IMendixObject;
import oidc.implementation.common.Constants;
import org.apache.commons.io.IOUtils;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.io.*;
import java.math.BigInteger;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.util.Date;

public class SecurityHelper {
    private final String ALG_START_WITH_ES = "ES";
    private final String ALG_START_WITH_PS = "PS";
    private final String ALG_END_WITH_384 = "384";
    private final String ALG_END_WITH_512 = "512";
    private final String PROVIDER = "BC";
    private final String JKS = "JKS";
    private final String PKCS_12 = "PKCS12";
    private final String RS_KEY_ALG = "RSA";
    private final String ES_KEY_ALG = "EC";
    private final int ALG_256_KEY_SIZE = 2048;
    private final int ALG_384_KEY_SIZE = 3072;
    private final int ALG_512_KEY_SIZE = 4096;
    private final String RS256_SIGN_ALGORITHM = "SHA256withRSA";
    private final String RS384_SIGN_ALGORITHM = "SHA384withRSA";
    private final String RS512_SIGN_ALGORITHM = "SHA512withRSA";
    private final String PS256_SIGN_ALGORITHM = "SHA256withRSAandMGF1";
    private final String PS384_SIGN_ALGORITHM = "SHA384withRSAandMGF1";
    private final String PS512_SIGN_ALGORITHM = "SHA512withRSAandMGF1";
    private final String ES256_SIGN_ALGORITHM = "SHA256withECDSA";
    private final String ES256_GEN_PARAMETER_SPEC = "secp256r1";
    private final String ES384_SIGN_ALGORITHM = "SHA384withECDSA";
    private final String ES384_GEN_PARAMETER_SPEC = "secp384r1";
    private final String ES512_SIGN_ALGORITHM = "SHA512withECDSA";
    private final String ES512_GEN_PARAMETER_SPEC = "secp521r1";
    private final ILogNode LOG = Core.getLogger(Constants.LOG_NODE);

    public  KeyStore generateKeyStore(String alias,String password,String algo,long keyPairExpirationDays) throws CoreException {
        try{
            deleteExistingKeyStoreFile(alias);

            Security.addProvider(new BouncyCastleProvider());
            KeyStoreAlgInfo algInfo = getKeyStoreAlgInfo(algo);
            KeyPair keyPair = generateKeyPair(algInfo);

            X509Certificate certificate = generateCertificate(keyPair,algInfo,keyPairExpirationDays);
            return storeInKeystore(getFile(alias),password,alias,keyPair.getPrivate(),certificate);
        }catch (Exception ex){
            LOG.error("Unable to generate credential:", ex);
            throw  new CoreException("Unable to generate credential");
        }


    }

    public  KeyStore getKeyStore(IMendixObject keyStoreObj,String password,String alg, IContext context) throws CoreException {
        try {
            KeyStore ks;
            File keystoreFile = deleteExistingKeyStoreFile(keyStoreObj.getValue(context,oidc.proxies.KeyStore.MemberNames.Alias.name()));
            try (InputStream inStr = Core.getFileDocumentContent(context, keyStoreObj);
                 FileOutputStream ous = new FileOutputStream(keystoreFile)) {
                int length = getKeyStoreAlgInfo(alg).getKeySize();
                ks = loadKeystore(inStr,password,length);
                IOUtils.copy(Core.getFileDocumentContent(context, keyStoreObj), ous);
                ous.flush();
            }
            return ks;
        }catch (Exception e){
             LOG.error("Unable to read credential:", e);
             throw new CoreException("Unable to read credential");
        }

    }



    public  File getFile(String alias){
        Path filePath = Paths.get(Core.getConfiguration().getTempPath().getAbsolutePath(),alias+"OIDCStore.keystore");
        return filePath.toFile();
    }

    private  KeyStore loadKeystore(InputStream input,String keystorePassword,int length) throws  KeyStoreException, NoSuchAlgorithmException, CertificateException, IOException {
        KeyStore keystore;
        input = new BufferedInputStream(input);
        input.mark(length * length);
        try {
            keystore = loadStore(input, keystorePassword, PKCS_12);
        } catch (IOException e) {
            input.reset();
            keystore = loadStore(input, keystorePassword, JKS);
        }
        return keystore;
    }

    private  KeyStore loadStore(InputStream input, String password, String type) throws KeyStoreException, NoSuchAlgorithmException, CertificateException, IOException {
        KeyStore ks = KeyStore.getInstance(type);
        char[] jksPassword = password.toCharArray();
        ks.load(input, jksPassword);
        input.close();
        return ks;
    }


    private  KeyStoreAlgInfo getKeyStoreAlgInfo(String algo){
        String keyAlgorithm = RS_KEY_ALG;
        String  signAlgorithm= RS256_SIGN_ALGORITHM;
        int keySize = ALG_256_KEY_SIZE;
        String genParameterSpec="";
        boolean isECAlg = false,isPSAlg=false;
        if(algo.startsWith(ALG_START_WITH_ES)){
            keyAlgorithm = ES_KEY_ALG;
            signAlgorithm= ES256_SIGN_ALGORITHM;
            isECAlg = true;
            genParameterSpec = ES256_GEN_PARAMETER_SPEC;
        } else if (algo.startsWith(ALG_START_WITH_PS)){
            isPSAlg = true;
            signAlgorithm= PS256_SIGN_ALGORITHM;
        }
        if(algo.endsWith(ALG_END_WITH_384)){
            keySize = ALG_384_KEY_SIZE;
            signAlgorithm= RS384_SIGN_ALGORITHM;
            if(isECAlg){
                signAlgorithm= ES384_SIGN_ALGORITHM;
                genParameterSpec = ES384_GEN_PARAMETER_SPEC;
            } else if (isPSAlg) {
                signAlgorithm= PS384_SIGN_ALGORITHM;
            }

        } else if(algo.endsWith(ALG_END_WITH_512)){
            keySize = ALG_512_KEY_SIZE;
            signAlgorithm= RS512_SIGN_ALGORITHM;
            if(isECAlg){
                signAlgorithm= ES512_SIGN_ALGORITHM ;
                genParameterSpec = ES512_GEN_PARAMETER_SPEC ;
            } else if (isPSAlg) {
                signAlgorithm= PS512_SIGN_ALGORITHM;
            }
        }
        return new KeyStoreAlgInfo(keyAlgorithm,keySize,signAlgorithm,isECAlg,genParameterSpec);
    }


    private  KeyPair generateKeyPair(KeyStoreAlgInfo algoIfo) throws NoSuchAlgorithmException, InvalidAlgorithmParameterException {
        KeyPairGenerator keyGenerator = KeyPairGenerator.getInstance(algoIfo.getKeyAlgorithm());

        if(algoIfo.isEllipticCurveSignatureAlgorithm()){
            //Generate Keypair for  ES256, ES384 or ES512 Alg
            keyGenerator.initialize(new ECGenParameterSpec(algoIfo.getGenParameterSpec()));
        }else{
            //Generate Keypair for RS512,RS256, RS384,PS256, PS384, or PS512 Alg
            keyGenerator.initialize(algoIfo.getKeySize());
        }
        LOG.debug("new key pair generated ");
        return keyGenerator.generateKeyPair();

    }


    private  X509Certificate generateCertificate(KeyPair keyPair,KeyStoreAlgInfo algInfo,long keyPairExpirationDays) throws Exception {
        String rootUrl = Core.getConfiguration().getApplicationRootUrl();
        String host = new URI(rootUrl).getHost();
        if (host == null) {
            throw new CoreException("Cannot derive certificate subject: ApplicationRootUrl '" + rootUrl + "' has no resolvable host");
        }
        X500Name subject = new X500Name("O=" + host);
        BigInteger serialNumber = BigInteger.valueOf(System.currentTimeMillis());
        Date startDate = new Date();
        Date endDate = new Date(System.currentTimeMillis() + (keyPairExpirationDays * 24 * 60 * 60 * 1000));

        X509v3CertificateBuilder certBuilder = new JcaX509v3CertificateBuilder(
                subject, serialNumber, startDate, endDate, subject, keyPair.getPublic());
        GeneralNames subjectAltNames = new GeneralNames(
                new GeneralName(GeneralName.uniformResourceIdentifier, rootUrl));
        certBuilder.addExtension(Extension.subjectAlternativeName, false, subjectAltNames);
        ContentSigner signer = new JcaContentSignerBuilder(algInfo.getSignAlgorithm())
                .setProvider(PROVIDER)
                .build(keyPair.getPrivate());
        return new JcaX509CertificateConverter()
                .setProvider(PROVIDER)
                .getCertificate(certBuilder.build(signer));
    }

    private  KeyStore storeInKeystore(File keystorePath, String keystorePassword, String alias, PrivateKey privateKey, Certificate certificate) throws Exception {
        KeyStore keyStore = KeyStore.getInstance(JKS);
        keyStore.load(null, keystorePassword.toCharArray()); // Create empty keystore
        keyStore.setKeyEntry(alias, privateKey, keystorePassword.toCharArray(), new Certificate[]{certificate});

        try (FileOutputStream fos = new FileOutputStream(keystorePath)) {
            keyStore.store(fos, keystorePassword.toCharArray());
        }
        LOG.debug("saved java Key Store");
        return keyStore;
    }


    public  File deleteExistingKeyStoreFile(String alias) {
        File keystoreFile = getFile(alias);
        if (keystoreFile.exists()) {
            if(!keystoreFile.delete()){
                LOG.warn(String.format("Unable to delete the %s file:",keystoreFile.getName()));
            }
        }
        return keystoreFile;
    }
}
