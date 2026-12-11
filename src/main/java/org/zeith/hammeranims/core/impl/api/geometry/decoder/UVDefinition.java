package org.zeith.hammeranims.core.impl.api.geometry.decoder;

import com.google.gson.*;
import lombok.EqualsAndHashCode;
import org.joml.*;
import org.zeith.hammeranims.core.client.model.CubeUVs;
import org.zeith.hammeranims.core.utils.EnumFacing;

import java.lang.reflect.Type;
import java.util.*;

public interface UVDefinition
{
	CubeUVs bake(Vector3f size);
	
	class Deserializer
			implements JsonDeserializer<UVDefinition>
	{
		private static final Simple.Deserializer simpleDecoder = new Simple.Deserializer();
		private static final PerFace.Deserializer perFaceDecoder = new PerFace.Deserializer();
		
		@Override
		public UVDefinition deserialize(JsonElement jsonIn, Type typeOfT, JsonDeserializationContext context)
				throws JsonParseException
		{
			if(jsonIn.isJsonArray())
			{
				return simpleDecoder.deserialize(jsonIn, typeOfT, context);
			} else
			{
				return perFaceDecoder.deserialize(jsonIn, typeOfT, context);
			}
		}
	}
	
	/**
	 * uv - The starting point in the texture foo.png (x -> horizontal, y -> vertical) for that cube.
	 */
	final class Simple
			implements UVDefinition
	{
		private final Vector2i uv;
		
		private Simple(Vector2i uv)
		{
			this.uv = uv;
		}
		
		@Override
		public CubeUVs bake(Vector3f size)
		{
			return new CubeUVs.BoxUVResolver(uv, size);
		}
		
		private static class Deserializer
				implements JsonDeserializer<Simple>
		{
			@Override
			public Simple deserialize(JsonElement jsonIn, Type typeOfT, JsonDeserializationContext context)
					throws JsonParseException
			{
				return new Simple(context.deserialize(jsonIn, Vector2i.class));
			}
		}
	}
	
	final class PerFace
			implements UVDefinition
	{
		private final EnumMap<EnumFacing, FaceUVDefinition> mappings;
		
		private PerFace(EnumMap<EnumFacing, FaceUVDefinition> mappings)
		{
			this.mappings = mappings;
		}
		
		@Override
		public CubeUVs bake(Vector3f size)
		{
			return new CubeUVs.FacedUVResolver(Collections.unmodifiableMap(mappings));
		}
		
		private static class Deserializer
				implements JsonDeserializer<PerFace>
		{
			public static final EnumFacing[] DIRECTIONS = EnumFacing.values();
			
			@Override
			public PerFace deserialize(JsonElement jsonIn, Type typeOfT, JsonDeserializationContext context)
					throws JsonParseException
			{
				JsonObject json = jsonIn.getAsJsonObject();
				EnumMap<EnumFacing, FaceUVDefinition> map = new EnumMap<>(EnumFacing.class);
				
				for(EnumFacing direction : DIRECTIONS)
				{
					if(!json.has(direction.getSerializedName())) continue;
					
					FaceUVDefinition face = context.deserialize(json.get(direction.getSerializedName()), FaceUVDefinition.class);
					if(face == null) continue;
					
					map.put(direction, face);
				}
				return new PerFace(map);
			}
		}
	}
	
	@EqualsAndHashCode
	class FaceUVDefinition
	{
		private final Vector2i uv;
		private final Vector2i size;
		private final int rotation;
		
		public FaceUVDefinition(Vector2i uv, Vector2i size, int rotation)
		{
			this.uv = uv;
			this.size = size;
			this.rotation = rotation;
		}
		
		public Vector2i uv()
		{
			return uv;
		}
		
		public Vector2i size()
		{
			return size;
		}
		
		public int rotation()
		{
			return rotation;
		}
		
		public static class Deserializer
				implements JsonDeserializer<FaceUVDefinition>
		{
			@Override
			public FaceUVDefinition deserialize(JsonElement jsonIn, Type typeOfT, JsonDeserializationContext context)
					throws JsonParseException
			{
				JsonObject json = jsonIn.getAsJsonObject();
				
				Vector2i uv = context.deserialize(json.get("uv"), Vector2i.class);
				Vector2i size = context.deserialize(json.get("uv_size"), Vector2i.class);
				
				int rotation = 0;
				JsonElement rot = json.get("uv_rotation");
				if(rot != null && !rot.isJsonNull())
				{
					if(!rot.isJsonPrimitive() || !rot.getAsJsonPrimitive().isNumber())
						throw new JsonParseException("uv_rotation must be a number.");
					rotation = rot.getAsInt();
					if(rotation < 0 || rotation >= 360 || rotation % 90 != 0)
						throw new JsonParseException("uv_rotation must be one of: 0, 90, 180 or 270.");
				}
				
				return new FaceUVDefinition(uv, size, rotation);
			}
		}
	}
}