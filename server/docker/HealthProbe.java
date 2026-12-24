import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class HealthProbe {
    public static void main(String[] args) throws Exception {
        URI target = URI.create(args[0]);
        if (target.getScheme().equals("tcp")) {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(target.getHost(), target.getPort()), 2000);
            }
        } else {
            try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
                var request = HttpRequest.newBuilder(target).timeout(Duration.ofSeconds(3)).GET().build();
                if (client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() != 200) {
                    System.exit(1);
                }
            }
        }
    }
}
