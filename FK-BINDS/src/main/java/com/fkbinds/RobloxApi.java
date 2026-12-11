package com.fkbinds;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

public class RobloxApi {
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Gson gson=new Gson();
    private JsonObject get(String url) throws Exception {
        HttpRequest req=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                .header("User-Agent","FK-BINDS/1.0").GET().build();
        HttpResponse<String> res=client.send(req,HttpResponse.BodyHandlers.ofString());
        if(res.statusCode()<200||res.statusCode()>=300) throw new IllegalStateException("Roblox API returned HTTP "+res.statusCode());
        return JsonParser.parseString(res.body()).getAsJsonObject();
    }
    public record GroupRole(long id,String name,int rank) {}
    public record User(String id,String name,String description) {}
    public record Membership(long groupId,long roleId,String roleName,int rank) {}

    public List<GroupRole> groupRoles(String groupId) throws Exception {
        JsonObject json=get("https://groups.roblox.com/v1/groups/"+groupId+"/roles");
        List<GroupRole> out=new ArrayList<>();
        for(JsonElement e:json.getAsJsonArray("roles")) {
            JsonObject o=e.getAsJsonObject();
            out.add(new GroupRole(o.get("id").getAsLong(),o.get("name").getAsString(),o.get("rank").getAsInt()));
        }
        return out;
    }
    public String groupName(String groupId) throws Exception {
        return get("https://groups.roblox.com/v1/groups/"+groupId).get("name").getAsString();
    }
    public User findUser(String username) throws Exception {
        JsonObject body=new JsonObject(); body.addProperty("usernames",username);body.addProperty("excludeBannedUsers",true);
        HttpRequest req=HttpRequest.newBuilder(URI.create("https://users.roblox.com/v1/usernames/users"))
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(gson.toJson(body))).build();
        HttpResponse<String> res=client.send(req,HttpResponse.BodyHandlers.ofString());
        if(res.statusCode()<200||res.statusCode()>=300) throw new IllegalStateException("Roblox username lookup failed (HTTP "+res.statusCode()+")");
        JsonArray arr=JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("data");
        if(arr.isEmpty()) throw new IllegalArgumentException("Roblox username not found.");
        JsonObject u=arr.get(0).getAsJsonObject();
        return userById(u.get("id").getAsString(),u.get("name").getAsString());
    }
    public User userById(String id,String fallbackName) throws Exception {
        JsonObject u=get("https://users.roblox.com/v1/users/"+id);
        return new User(id,u.has("name")?u.get("name").getAsString():fallbackName,u.has("description")?u.get("description").getAsString():"");
    }
    public List<Membership> memberships(String userId) throws Exception {
        JsonObject json=get("https://groups.roblox.com/v2/users/"+userId+"/groups/roles");
        List<Membership> out=new ArrayList<>();
        for(JsonElement e:json.getAsJsonArray("data")) {
            JsonObject o=e.getAsJsonObject(), g=o.getAsJsonObject("group"), r=o.getAsJsonObject("role");
            out.add(new Membership(g.get("id").getAsLong(),r.get("id").getAsLong(),r.get("name").getAsString(),r.get("rank").getAsInt()));
        }
        return out;
    }
}
