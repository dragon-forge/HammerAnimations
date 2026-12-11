package org.zeith.hammeranims.core.client.model;

import org.zeith.hammeranims.core.impl.api.geometry.decoder.UVDefinition;
import org.zeith.hammeranims.core.utils.EnumFacing;
import org.zeith.hammeranims.joml.*;

import javax.annotation.Nullable;
import java.lang.Math;
import java.util.Map;

public interface CubeUVs
{
	@Nullable
	SizedUV get(EnumFacing direction);
	
	class BoxUVResolver
			implements CubeUVs
	{
		private final Vector2i uv;
		private final Vector3f size;
		
		public BoxUVResolver(Vector2i uv, Vector3f size)
		{
			this.uv = uv;
			this.size = size;
		}
		
		@Override
		public SizedUV get(EnumFacing direction)
		{
			switch(direction)
			{
				case EAST:
					return SizedUV.fromFloats(uv.x(),
							uv.y() + depth(), uv.x() + depth(), uv.y() + depth() + height()
					);
				case WEST:
					return SizedUV.fromFloats(
							uv.x() + depth() + width(),
							uv.y() + depth(), uv.x() + depth() + width() + depth(), uv.y() + depth() + height()
					);
				case DOWN:
					return SizedUV.fromFloats(
							uv.x() + depth() + width(), uv.y() + depth(), uv.x() + depth() + width() + width(), uv.y());
				case UP:
					return SizedUV.fromFloats(
							uv.x() + depth(), uv.y(), uv.x() + depth() + width(), uv.y() + depth());
				case NORTH:
					return SizedUV.fromFloats(
							uv.x() + depth(),
							uv.y() + depth(), uv.x() + depth() + width(), uv.y() + depth() + height()
					);
				case SOUTH:
					return SizedUV.fromFloats(
							uv.x() + depth() + width() + depth(),
							uv.y() + depth(),
							uv.x() + depth() + width() + depth() + width(), uv.y() + depth() + height()
					);
				default:
					throw new IllegalStateException("Wtf?");
			}
		}
		
		public int width()
		{
			return (int) size.x();
		}
		
		public int height()
		{
			return (int) size.y();
		}
		
		public int depth()
		{
			return (int) size.z();
		}
	}
	
	class FacedUVResolver
			implements CubeUVs
	{
		private final Map<EnumFacing, UVDefinition.FaceUVDefinition> mappings;
		
		public FacedUVResolver(Map<EnumFacing, UVDefinition.FaceUVDefinition> mappings)
		{
			this.mappings = mappings;
		}
		
		@Override
		public SizedUV get(EnumFacing direction)
		{
			UVDefinition.FaceUVDefinition def = mappings.get(direction);
			if(def == null) return null;
			
			Vector2i uv = def.uv();
			Vector2i size = def.size();
			int u1 = uv.x();
			int v1 = uv.y();
			int u2 = u1 + size.x();
			int v2 = v1 + size.y();
			
			return new SizedUV(u1, v1, u2, v2, def.rotation());
		}
	}
	
	class SizedUV
	{
		private final int u1;
		private final int v1;
		private final int u2;
		private final int v2;
		private final int rotation;
		
		public SizedUV(int u1, int v1, int u2, int v2, int rotation)
		{
			this.u1 = u1;
			this.v1 = v1;
			this.u2 = u2;
			this.v2 = v2;
			this.rotation = rotation;
		}
		
		public int u1()
		{
			return u1;
		}
		
		public int v1()
		{
			return v1;
		}
		
		public int u2()
		{
			return u2;
		}
		
		public int v2()
		{
			return v2;
		}
		
		public int rotation()
		{
			return rotation;
		}
		
		public void getCorners(float[] out)
		{
			float u1 = this.u1;
			float v1 = this.v1;
			float u2 = this.u2;
			float v2 = this.v2;
			
			switch(rotation)
			{
				case 90:
				{
					out[0] = u1; out[1] = v2;
					out[2] = u2; out[3] = v2;
					out[4] = u2; out[5] = v1;
					out[6] = u1; out[7] = v1;
					break;
				}
				case 180:
				{
					out[0] = u2; out[1] = v2;
					out[2] = u2; out[3] = v1;
					out[4] = u1; out[5] = v1;
					out[6] = u1; out[7] = v2;
					break;
				}
				case 270:
				{
					out[0] = u2; out[1] = v1;
					out[2] = u1; out[3] = v1;
					out[4] = u1; out[5] = v2;
					out[6] = u2; out[7] = v2;
					break;
				}
				default:
				{
					out[0] = u1; out[1] = v1;
					out[2] = u1; out[3] = v2;
					out[4] = u2; out[5] = v2;
					out[6] = u2; out[7] = v1;
					break;
				}
			}
		}
		
		public static SizedUV fromFloats(float u1, float v1, float u2, float v2)
		{
			return new SizedUV((int) Math.ceil(u1), (int) Math.ceil(v1), (int) Math.ceil(u2), (int) Math.ceil(v2), 0);
		}
	}
}