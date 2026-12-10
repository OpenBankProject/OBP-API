/**
Open Bank Project - API
Copyright (C) 2011-2026, TESOBE GmbH.

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU Affero General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU Affero General Public License for more details.

You should have received a copy of the GNU Affero General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.

Email: contact@tesobe.com
TESOBE GmbH.
Osloer Strasse 16/17
Berlin 13359, Germany

This product includes software developed at
TESOBE (http://www.tesobe.com/)

  */

// Hand-written to match the scalapb-generated shape used elsewhere in the
// gRPC layer (see chat/api/StreamMessagesRequest.scala). No protoc plugin is
// wired into the Maven build.
//
// Protofile syntax: PROTO3

package code.obp.grpc.logcache.api

@SerialVersionUID(0L)
final case class StreamLogCacheRequest(
    level: _root_.scala.Int = 0
    ) extends scalapb.GeneratedMessage with scalapb.Message[StreamLogCacheRequest] with scalapb.lenses.Updatable[StreamLogCacheRequest] {
    @transient
    private[this] var __serializedSizeCachedValue: _root_.scala.Int = 0
    private[this] def __computeSerializedValue(): _root_.scala.Int = {
      var __size = 0
      if (level != 0) { __size += _root_.com.google.protobuf.CodedOutputStream.computeEnumSize(1, level) }
      __size
    }
    final override def serializedSize: _root_.scala.Int = {
      var read = __serializedSizeCachedValue
      if (read == 0) {
        read = __computeSerializedValue()
        __serializedSizeCachedValue = read
      }
      read
    }
    def writeTo(`_output__`: _root_.com.google.protobuf.CodedOutputStream): _root_.scala.Unit = {
      {
        val __v = level
        if (__v != 0) {
          _output__.writeEnum(1, __v)
        }
      };
    }
    def mergeFrom(`_input__`: _root_.com.google.protobuf.CodedInputStream): code.obp.grpc.logcache.api.StreamLogCacheRequest = {
      var __level = this.level
      var _done__ = false
      while (!_done__) {
        val _tag__ = _input__.readTag()
        _tag__ match {
          case 0 => _done__ = true
          case 8 =>
            __level = _input__.readEnum()
          case tag => _input__.skipField(tag)
        }
      }
      code.obp.grpc.logcache.api.StreamLogCacheRequest(
          level = __level
      )
    }
    def withLevel(__v: _root_.scala.Int): StreamLogCacheRequest = copy(level = __v)
    def getFieldByNumber(__fieldNumber: _root_.scala.Int): scala.Any = {
      (__fieldNumber: @_root_.scala.unchecked) match {
        case 1 => {
          val __t = level
          if (__t != 0) __t else null
        }
      }
    }
    def getField(__field: _root_.scalapb.descriptors.FieldDescriptor): _root_.scalapb.descriptors.PValue = {
      require(__field.containingMessage eq companion.scalaDescriptor)
      (__field.number: @_root_.scala.unchecked) match {
        case 1 => _root_.scalapb.descriptors.PInt(level)
      }
    }
    def toProtoString: _root_.scala.Predef.String = _root_.scalapb.TextFormat.printToUnicodeString(this)
    def companion: code.obp.grpc.logcache.api.StreamLogCacheRequest.type = code.obp.grpc.logcache.api.StreamLogCacheRequest
}

object StreamLogCacheRequest extends scalapb.GeneratedMessageCompanion[code.obp.grpc.logcache.api.StreamLogCacheRequest] {
  implicit def messageCompanion: scalapb.GeneratedMessageCompanion[code.obp.grpc.logcache.api.StreamLogCacheRequest] = this
  def fromFieldsMap(__fieldsMap: scala.collection.immutable.Map[_root_.com.google.protobuf.Descriptors.FieldDescriptor, scala.Any]): code.obp.grpc.logcache.api.StreamLogCacheRequest = {
    require(__fieldsMap.keys.forall(_.getContainingType() == javaDescriptor), "FieldDescriptor does not match message type.")
    val __fields = javaDescriptor.getFields
    code.obp.grpc.logcache.api.StreamLogCacheRequest(
      __fieldsMap.get(__fields.get(0)).map(_.asInstanceOf[_root_.com.google.protobuf.Descriptors.EnumValueDescriptor].getNumber).getOrElse(0)
    )
  }
  implicit def messageReads: _root_.scalapb.descriptors.Reads[code.obp.grpc.logcache.api.StreamLogCacheRequest] = _root_.scalapb.descriptors.Reads{
    case _root_.scalapb.descriptors.PMessage(__fieldsMap) =>
      require(__fieldsMap.keys.forall(_.containingMessage == scalaDescriptor), "FieldDescriptor does not match message type.")
      code.obp.grpc.logcache.api.StreamLogCacheRequest(
        __fieldsMap.get(scalaDescriptor.findFieldByNumber(1).get).map(_.as[_root_.scala.Int]).getOrElse(0)
      )
    case _ => throw new RuntimeException("Expected PMessage")
  }
  def javaDescriptor: _root_.com.google.protobuf.Descriptors.Descriptor = LogCacheProto.javaDescriptor.getMessageTypes.get(0)
  def scalaDescriptor: _root_.scalapb.descriptors.Descriptor = throw new UnsupportedOperationException("scalaDescriptor not available")
  def messageCompanionForFieldNumber(__number: _root_.scala.Int): _root_.scalapb.GeneratedMessageCompanion[_] = throw new MatchError(__number)
  lazy val nestedMessagesCompanions: Seq[_root_.scalapb.GeneratedMessageCompanion[_ <: _root_.scalapb.GeneratedMessage]] = Seq.empty
  def enumCompanionForFieldNumber(__fieldNumber: _root_.scala.Int): _root_.scalapb.GeneratedEnumCompanion[_] = throw new MatchError(__fieldNumber)
  lazy val defaultInstance = code.obp.grpc.logcache.api.StreamLogCacheRequest(
  )
  implicit class StreamLogCacheRequestLens[UpperPB](_l: _root_.scalapb.lenses.Lens[UpperPB, code.obp.grpc.logcache.api.StreamLogCacheRequest]) extends _root_.scalapb.lenses.ObjectLens[UpperPB, code.obp.grpc.logcache.api.StreamLogCacheRequest](_l) {
    def level: _root_.scalapb.lenses.Lens[UpperPB, _root_.scala.Int] = field(_.level)((c_, f_) => c_.copy(level = f_))
  }
  final val LEVEL_FIELD_NUMBER = 1
}
