import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;

import java.io.File;
import java.io.FileInputStream;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;

/** 用 apksig 的 v1+v2+v3 方案签名，并自检。 */
public final class Sign {

    public static void main(String[] args) throws Exception {
        File in = new File(args[0]);
        File out = new File(args[1]);
        File ks = new File(args[2]);
        String alias = args[3];
        String pass = args[4];

        KeyStore store = KeyStore.getInstance("PKCS12");
        FileInputStream fis = new FileInputStream(ks);
        try {
            store.load(fis, pass.toCharArray());
        } finally {
            fis.close();
        }
        PrivateKey key = (PrivateKey) store.getKey(alias, pass.toCharArray());
        Certificate[] chain = store.getCertificateChain(alias);
        List<X509Certificate> certs = new ArrayList<X509Certificate>();
        for (Certificate c : chain) {
            certs.add((X509Certificate) c);
        }

        ApkSigner.SignerConfig signer =
                new ApkSigner.SignerConfig.Builder(alias, key, certs).build();
        List<ApkSigner.SignerConfig> signers = new ArrayList<ApkSigner.SignerConfig>();
        signers.add(signer);

        ApkSigner.Builder builder = new ApkSigner.Builder(signers);
        builder.setInputApk(in);
        builder.setOutputApk(out);
        builder.setMinSdkVersion(21);
        builder.setV1SigningEnabled(true);
        builder.setV2SigningEnabled(true);
        builder.setV3SigningEnabled(true);
        builder.build().sign();
        System.out.println("signed -> " + out.getPath() + " (" + out.length() + " bytes)");

        ApkVerifier.Result r = new ApkVerifier.Builder(out).setMinCheckedPlatformVersion(21).build().verify();
        System.out.println("verify: ok=" + r.isVerified()
                + " v1=" + r.isVerifiedUsingV1Scheme()
                + " v2=" + r.isVerifiedUsingV2Scheme()
                + " v3=" + r.isVerifiedUsingV3Scheme());
        if (!r.isVerified()) {
            throw new IllegalStateException("signature verify failed: " + r.getErrors());
        }
    }
}
