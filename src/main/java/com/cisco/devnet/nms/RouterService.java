package com.cisco.devnet.nms;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.socket.ConnectionSocketFactory;
import org.apache.hc.client5.http.socket.PlainConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.core5.http.config.Registry;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.ssl.SSLContexts;
import org.apache.hc.core5.ssl.TrustStrategy;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

@Service
public class RouterService {

    private static final String[] HOSTS = {
            "10.10.20.48",
            "sandbox-iosxe-latest-1.cisco.com",
            "sandbox-iosxe-recomm-1.cisco.com"
    };
    private static final String RESTCONF_PATH = "/restconf/data/ietf-interfaces:interfaces";
    private static final String USERNAME = "developer";
    private static final String PASSWORD = "C1sco12345";

    public static class InterfaceInfo {
        public String name;
        public String description;
        public String type;
        public String state;
        public String ipv4;
        public String prefixLength;
        public String ipv6;

        public InterfaceInfo(String name, String description, String type, String state, String ipv4, String prefixLength, String ipv6) {
            this.name = name;
            this.description = description;
            this.type = type;
            this.state = state;
            this.ipv4 = ipv4;
            this.prefixLength = prefixLength;
            this.ipv6 = ipv6;
        }
    }

    public static class ConfigResult {
        public List<InterfaceInfo> interfaces;
        public boolean isMock;

        public ConfigResult(List<InterfaceInfo> interfaces, boolean isMock) {
            this.interfaces = interfaces;
            this.isMock = isMock;
        }
    }

    private CloseableHttpClient createInsecureHttpClient() throws Exception {
        TrustStrategy acceptingTrustStrategy = (cert, authType) -> true;
        SSLContext sslContext = SSLContexts.custom().loadTrustMaterial(null, acceptingTrustStrategy).build();
        SSLConnectionSocketFactory sslsf = new SSLConnectionSocketFactory(sslContext, NoopHostnameVerifier.INSTANCE);

        Registry<ConnectionSocketFactory> socketFactoryRegistry = RegistryBuilder.<ConnectionSocketFactory>create()
                .register("https", sslsf)
                .register("http", new PlainConnectionSocketFactory())
                .build();

        PoolingHttpClientConnectionManager connectionManager = new PoolingHttpClientConnectionManager(socketFactoryRegistry);

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(org.apache.hc.core5.util.Timeout.ofSeconds(8))
                .setResponseTimeout(org.apache.hc.core5.util.Timeout.ofSeconds(12))
                .build();

        return HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .build();
    }

    public ConfigResult fetchConfig() {
        try (CloseableHttpClient httpClient = createInsecureHttpClient()) {
            for (String host : HOSTS) {
                String url = "https://" + host + ":443" + RESTCONF_PATH;
                HttpGet request = new HttpGet(url);
                String auth = USERNAME + ":" + PASSWORD;
                String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes(StandardCharsets.UTF_8));
                request.setHeader("Authorization", "Basic " + encodedAuth);
                request.setHeader("Accept", "application/yang-data+json");

                try (CloseableHttpResponse response = httpClient.execute(request)) {
                    if (response.getCode() == 200) {
                        String jsonResponse = EntityUtils.toString(response.getEntity());
                        return new ConfigResult(parseInterfaces(jsonResponse), false);
                    }
                } catch (Exception e) {
                    System.out.println("Failed to connect to " + host + ": " + e.getMessage());
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        return new ConfigResult(getMockData(), true);
    }

    private List<InterfaceInfo> parseInterfaces(String json) {
        List<InterfaceInfo> result = new ArrayList<>();
        try {
            ObjectMapper mapper = new ObjectMapper();
            JsonNode root = mapper.readTree(json);
            JsonNode interfaces = root.path("ietf-interfaces:interfaces").path("interface");
            if (interfaces.isMissingNode()) {
                interfaces = root.path("interfaces").path("interface");
            }

            if (interfaces.isArray()) {
                for (JsonNode iface : interfaces) {
                    String name = iface.path("name").asText("N/A");
                    String description = iface.path("description").asText("N/A");
                    String type = iface.path("type").asText("N/A");
                    if (type.contains(":")) {
                        type = type.substring(type.indexOf(":") + 1);
                    }
                    String state = iface.path("enabled").asBoolean(true) ? "UP" : "DOWN";

                    String ipv4 = "N/A";
                    String prefix = "N/A";
                    JsonNode ipv4Node = iface.path("ietf-ip:ipv4").path("address");
                    if (ipv4Node.isArray() && ipv4Node.size() > 0) {
                        ipv4 = ipv4Node.get(0).path("ip").asText("N/A");
                        prefix = ipv4Node.get(0).path("netmask").asText(ipv4Node.get(0).path("prefix-length").asText("N/A"));
                    }

                    String ipv6 = "N/A";
                    JsonNode ipv6Node = iface.path("ietf-ip:ipv6").path("address");
                    if (ipv6Node.isArray() && ipv6Node.size() > 0) {
                        ipv6 = ipv6Node.get(0).path("ip").asText("N/A");
                    }

                    result.add(new InterfaceInfo(name, description, type, state, ipv4, prefix, ipv6));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return result;
    }

    private List<InterfaceInfo> getMockData() {
        List<InterfaceInfo> mock = new ArrayList<>();
        mock.add(new InterfaceInfo("GigabitEthernet1", "Management Interface", "ethernetCsmacd", "UP", "10.10.20.48", "255.255.255.0", "N/A"));
        mock.add(new InterfaceInfo("GigabitEthernet2", "Network Interface 2", "ethernetCsmacd", "UP", "192.168.1.1", "24", "fe80::2"));
        mock.add(new InterfaceInfo("GigabitEthernet3", "Network Interface 3", "ethernetCsmacd", "DOWN", "N/A", "N/A", "N/A"));
        mock.add(new InterfaceInfo("Loopback0", "Internal Loopback", "softwareLoopback", "UP", "1.1.1.1", "32", "N/A"));
        mock.add(new InterfaceInfo("Loopback1", "Secondary Loopback", "softwareLoopback", "UP", "2.2.2.2", "32", "N/A"));
        mock.add(new InterfaceInfo("Tunnel0", "VPN Tunnel", "tunnel", "UP", "172.16.0.1", "30", "N/A"));
        mock.add(new InterfaceInfo("VirtualPortGroup0", "Virtual Port", "propVirtual", "UP", "192.168.122.1", "24", "N/A"));
        return mock;
    }

    public String parseYang() {
        StringBuilder output = new StringBuilder();
        try {
            InputStream in = getClass().getClassLoader().getResourceAsStream("ietf-interfaces.yang");
            if (in == null) {
                return "Error: ietf-interfaces.yang not found in classpath.";
            }
            Path tempFile = Files.createTempFile("ietf-interfaces", ".yang");
            Files.copy(in, tempFile, StandardCopyOption.REPLACE_EXISTING);

            try (BufferedReader reader = new BufferedReader(new FileReader(tempFile.toFile()))) {
                String line;
                int depth = 0;
                boolean inDescription = false;

                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();

                    if (inDescription) {
                        if (trimmed.endsWith(";")) {
                            inDescription = false;
                        }
                        continue;
                    }

                    if (trimmed.startsWith("description ") || trimmed.startsWith("reference ")) {
                        if (!trimmed.endsWith(";")) {
                            inDescription = true;
                        }
                        continue;
                    }

                    // Keep track of depth using braces, we need to adjust before printing for closing braces
                    if (trimmed.startsWith("}")) {
                        depth = Math.max(0, depth - 1);
                    }

                    if (isStructural(trimmed)) {
                        for (int i = 0; i < depth; i++) {
                            output.append("  ");
                        }
                        // For display, trim any trailing brace on the structural line to make it cleaner
                        String displayLine = trimmed.replaceAll("\\s*\\{\\s*$", "");
                        output.append("|-- ").append(displayLine).append("\n");
                    }

                    if (trimmed.endsWith("{") || (trimmed.contains("{") && !trimmed.contains("}"))) {
                        depth++;
                    }
                }
            }
            Files.delete(tempFile);
        } catch (Exception e) {
            e.printStackTrace();
            return "Error parsing YANG file: " + e.getMessage();
        }
        return output.toString();
    }

    private boolean isStructural(String line) {
        String[] keywords = {"module ", "container ", "list ", "leaf ", "type ", "leaf-list ", "choice ", "case ", "grouping ", "uses ", "rpc ", "notification "};
        for (String kw : keywords) {
            if (line.startsWith(kw)) {
                return true;
            }
        }
        return false;
    }
}
